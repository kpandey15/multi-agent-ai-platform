package io.github.kpandey15.agent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Streams one reply as server-sent events: {@code agent} once, {@code token} many times, then {@code done}.
 * {@code error} replaces {@code done} if something fails. Internal only: chat-service has already checked the user.
 */
@RestController
class AgentController {

    private static final Logger log = LoggerFactory.getLogger(AgentController.class);

    private final AgentGraph graph;
    private final ChatClient model;
    private final Duration stallTimeout;

    AgentController(AgentGraph graph, ChatClient model, @Value("${app.stall-timeout}") Duration stallTimeout) {
        this.graph = graph;
        this.model = model;
        this.stallTimeout = stallTimeout;
    }

    @PostMapping(path = "/internal/agent/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    Flux<ServerSentEvent<Map<String, String>>> stream(@Valid @RequestBody StreamRequest request) {
        return Mono.fromCallable(() -> graph.plan(request.messages()))
                .subscribeOn(Schedulers.boundedElastic()) // routing blocks, so keep it off the event loop
                .flatMapMany(plan -> Flux.concat(
                        Flux.just(event("agent", Map.of("agent", plan.agent()))),
                        answer(plan, request.messages()).map(text -> event("token", Map.of("text", text))),
                        Flux.just(event("done", Map.of()))))
                .timeout(stallTimeout)
                .onErrorResume(e -> {
                    log.error("Reply failed", e);
                    return Flux.just(event("error", Map.of("message", "The model could not answer")));
                });
    }

    private Flux<String> answer(AgentGraph.Plan plan, List<Turn> conversation) {
        List<Message> messages = conversation.stream().map(AgentController::toMessage).toList();
        return model.prompt().system(plan.instructions()).messages(messages).stream().content();
    }

    private static Message toMessage(Turn turn) {
        return turn.role().equals("user") ? new UserMessage(turn.content()) : new AssistantMessage(turn.content());
    }

    private static ServerSentEvent<Map<String, String>> event(String name, Map<String, String> data) {
        return ServerSentEvent.<Map<String, String>>builder().event(name).data(data).build();
    }

    record StreamRequest(@NotEmpty List<@Valid Turn> messages) {
    }
}
