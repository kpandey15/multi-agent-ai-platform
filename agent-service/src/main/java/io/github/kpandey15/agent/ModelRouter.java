package io.github.kpandey15.agent;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

/** Asks the model to classify the question. Falls back to general chat, so routing never blocks an answer. */
@Component
class ModelRouter implements Router {

    private static final Logger log = LoggerFactory.getLogger(ModelRouter.class);
    private static final int CONTEXT_TURNS = 4;
    private static final int MAX_TURN_LENGTH = 500;

    private static final String INSTRUCTIONS = """
            You route messages to specialists. Do not answer the message.
            Reply with exactly one word from this list:
            """ + Arrays.stream(AgentType.values())
                    .map(type -> type.id() + ": " + type.handles())
                    .collect(Collectors.joining("\n"));

    private final ChatClient model;

    ModelRouter(ChatClient model) {
        this.model = model;
    }

    @Override
    public AgentType route(List<Turn> conversation) {
        try {
            // Recent turns matter: "now make it shorter" only makes sense with what came before.
            String recent = conversation.stream()
                    .skip(Math.max(0, conversation.size() - CONTEXT_TURNS))
                    .map(turn -> turn.role() + ": " + shorten(turn.content()))
                    .collect(Collectors.joining("\n"));
            String answer = model.prompt()
                    .system(INSTRUCTIONS)
                    .messages(new UserMessage("Conversation:\n" + recent + "\n\nWhich specialist handles the last user message?"))
                    .call()
                    .content();
            return parse(answer);
        } catch (RuntimeException e) {
            log.warn("Routing failed, using general chat: {}", e.toString());
            return AgentType.CHAT;
        }
    }

    /** Small models add punctuation or extra words, so take the first specialist mentioned. */
    static AgentType parse(String answer) {
        if (answer == null) {
            return AgentType.CHAT;
        }
        String names = Arrays.stream(AgentType.values()).map(AgentType::id).collect(Collectors.joining("|"));
        var match = Pattern.compile("\\b(" + names + ")\\b").matcher(answer.toLowerCase(Locale.ROOT));
        return match.find() ? AgentType.valueOf(match.group(1).toUpperCase(Locale.ROOT)) : AgentType.CHAT;
    }

    private static String shorten(String text) {
        return text.length() <= MAX_TURN_LENGTH ? text : text.substring(0, MAX_TURN_LENGTH) + "...";
    }
}
