package io.github.kpandey15.chat.conversation;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** Stored apart from the conversation, because one MongoDB document cannot grow past 16 MB. */
@Document("messages")
@CompoundIndex(def = "{'conversationId': 1, 'createdAt': 1}")
public record Message(
        @Id String id, String conversationId, String role, String content, String agent, Instant createdAt) {

    static Message fromUser(String conversationId, String content) {
        return new Message(null, conversationId, "user", content, null, Instant.now());
    }

    static Message fromAssistant(String conversationId, String content, String agent) {
        return new Message(null, conversationId, "assistant", content, agent, Instant.now());
    }
}
