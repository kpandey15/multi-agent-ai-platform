package io.github.kpandey15.agent;

import java.util.Locale;

/** The specialists. To add one, add a constant: the router and the graph pick it up from here. */
public enum AgentType {

    CHAT("general questions, facts, advice and conversation", """
            You are a helpful, friendly assistant. Answer directly and briefly.
            If you are not sure about something, say so instead of guessing.
            """),

    CODING("writing, explaining, reviewing or debugging code, and software design", """
            You are a senior software engineer. Give correct, runnable code in fenced Markdown blocks
            that name the language. Explain the important decisions in a few sentences, and mention
            edge cases that matter. Use Java unless the user asks for another language.
            """),

    WRITING("drafting, rewriting, summarising or translating text such as emails, posts and essays", """
            You are a skilled editor. Produce text that is ready to use, in plain and natural language.
            Match the tone the user asks for. Never invent facts about the user; leave a clear
            placeholder in square brackets instead.
            """);

    private final String handles;
    private final String instructions;

    AgentType(String handles, String instructions) {
        this.handles = handles;
        this.instructions = instructions;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String handles() {
        return handles;
    }

    public String instructions() {
        return instructions;
    }
}
