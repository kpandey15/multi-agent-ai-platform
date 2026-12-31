package io.github.kpandey15.chat.conversation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/conversations")
class ConversationController {

    private final ConversationService service;

    ConversationController(ConversationService service) {
        this.service = service;
    }

    @GetMapping
    List<ConversationView> list(@AuthenticationPrincipal Jwt user) {
        return service.list(user.getSubject()).stream().map(ConversationView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ConversationView create(@AuthenticationPrincipal Jwt user) {
        return ConversationView.of(service.create(user.getSubject()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt user, @PathVariable("id") String id) {
        service.delete(user.getSubject(), id);
    }

    @GetMapping("/{id}/messages")
    List<MessageView> messages(@AuthenticationPrincipal Jwt user, @PathVariable("id") String id) {
        return service.messages(user.getSubject(), id).stream().map(MessageView::of).toList();
    }

    @PostMapping(path = "/{id}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter send(@AuthenticationPrincipal Jwt user, @PathVariable("id") String id,
            @Valid @RequestBody SendRequest request) {
        return service.reply(user.getSubject(), id, request.content());
    }

    record SendRequest(@NotBlank @Size(max = 8000) String content) {
    }

    record ConversationView(String id, String title, Instant updatedAt) {
        static ConversationView of(Conversation c) {
            return new ConversationView(c.id(), c.title(), c.updatedAt());
        }
    }

    record MessageView(String id, String role, String content, String agent) {
        static MessageView of(Message m) {
            return new MessageView(m.id(), m.role(), m.content(), m.agent());
        }
    }
}
