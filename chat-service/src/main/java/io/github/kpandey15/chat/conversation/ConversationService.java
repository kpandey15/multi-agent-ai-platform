package io.github.kpandey15.chat.conversation;

import io.github.kpandey15.chat.ApiException;
import io.github.kpandey15.chat.AppProperties;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;

@Service
class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final AgentClient agents;
    private final AppProperties properties;

    ConversationService(ConversationRepository conversations, MessageRepository messages, AgentClient agents,
            AppProperties properties) {
        this.conversations = conversations;
        this.messages = messages;
        this.agents = agents;
        this.properties = properties;
    }

    List<Conversation> list(String userId) {
        return conversations.findTop100ByUserIdOrderByUpdatedAtDesc(userId);
    }

    Conversation create(String userId) {
        return conversations.insert(Conversation.startedBy(userId));
    }

    List<Message> messages(String userId, String conversationId) {
        find(userId, conversationId);
        return messages.findByConversationIdOrderByCreatedAtAsc(conversationId);
    }

    void delete(String userId, String conversationId) {
        find(userId, conversationId);
        messages.deleteByConversationId(conversationId);
        conversations.deleteById(conversationId);
    }

    /** Saves the user's message, then streams the agent's answer in the background. */
    SseEmitter reply(String userId, String conversationId, String content) {
        Conversation conversation = find(userId, conversationId);
        messages.insert(Message.fromUser(conversationId, content));
        conversations.save(conversation.continuedWith(content));

        SseEmitter emitter = new SseEmitter(0L); // no overall limit; agent-service times out a stalled model
        Thread.ofVirtual().name("reply-" + conversationId).start(() -> stream(conversationId, emitter));
        return emitter;
    }

    private void stream(String conversationId, SseEmitter emitter) {
        Reply reply = new Reply(emitter);
        try {
            agents.stream(recentHistory(conversationId), reply);
            if (!reply.finished) {
                throw new IOException("The agent stopped before finishing");
            }
            // Save before announcing "done", so a client that reloads straight away sees the answer.
            messages.insert(Message.fromAssistant(conversationId, reply.text.toString(), reply.agent));
            reply.send("done", Map.of());
            emitter.complete();
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Reply failed for conversation {}: {}", conversationId, e.toString());
            fail(emitter);
        }
    }

    private static void fail(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name("error")
                    .data(Map.of("message", "The assistant could not finish this reply. Please try again.")));
            emitter.complete();
        } catch (IOException | IllegalStateException e) {
            emitter.completeWithError(e); // the browser has already gone
        }
    }

    private List<Message> recentHistory(String conversationId) {
        return messages.findByConversationIdOrderByCreatedAtDesc(conversationId, Limit.of(properties.historySize()))
                .reversed();
    }

    private Conversation find(String userId, String conversationId) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Conversation not found"));
    }

    /** Passes events on to the browser while collecting the full answer. */
    private static final class Reply implements AgentClient.EventListener {

        private final SseEmitter emitter;
        private final StringBuilder text = new StringBuilder();
        private String agent;
        private boolean finished;

        private Reply(SseEmitter emitter) {
            this.emitter = emitter;
        }

        @Override
        public void on(String event, JsonNode data) throws IOException {
            switch (event) {
                case "agent" -> {
                    agent = data.path("agent").asString();
                    send("agent", Map.of("agent", agent));
                }
                case "token" -> {
                    String token = data.path("text").asString();
                    text.append(token);
                    send("token", Map.of("text", token));
                }
                case "done" -> finished = true;
                case "error" -> throw new IOException("agent-service reported an error");
                default -> log.debug("Ignoring unknown event {}", event);
            }
        }

        private void send(String event, Map<String, String> data) throws IOException {
            emitter.send(SseEmitter.event().name(event).data(data));
        }
    }
}
