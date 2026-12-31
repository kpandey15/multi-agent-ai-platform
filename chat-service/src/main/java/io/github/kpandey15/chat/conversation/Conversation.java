package io.github.kpandey15.chat.conversation;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("conversations")
@CompoundIndex(def = "{'userId': 1, 'updatedAt': -1}")
public record Conversation(@Id String id, String userId, String title, Instant createdAt, Instant updatedAt) {

    static final String UNTITLED = "New chat";
    private static final int MAX_TITLE = 60;

    static Conversation startedBy(String userId) {
        Instant now = Instant.now();
        return new Conversation(null, userId, UNTITLED, now, now);
    }

    /** Moves the conversation to the top of the list, naming it after its first message. */
    Conversation continuedWith(String message) {
        return new Conversation(id, userId, UNTITLED.equals(title) ? titleFrom(message) : title, createdAt, Instant.now());
    }

    private static String titleFrom(String message) {
        String line = message.strip().replaceAll("\\s+", " ");
        return line.length() <= MAX_TITLE ? line : line.substring(0, MAX_TITLE - 1).strip() + "…";
    }
}
