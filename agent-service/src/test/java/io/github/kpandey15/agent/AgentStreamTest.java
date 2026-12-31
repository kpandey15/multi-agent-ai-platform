package io.github.kpandey15.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Runs the real service against a fake Ollama, so the test is fast and gives the same result every time. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AgentStreamTest {

    private static final HttpServer OLLAMA = startOllama();
    private static volatile boolean modelIsBroken;

    @Value("${local.server.port}")
    private int port;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("OLLAMA_BASE_URL", () -> "http://localhost:" + OLLAMA.getAddress().getPort());
        registry.add("spring.ai.retry.max-attempts", () -> 1);
    }

    @BeforeEach
    void healthyModel() {
        modelIsBroken = false;
    }

    @AfterAll
    static void stop() {
        OLLAMA.stop(0);
    }

    @Test
    void namesTheAgentThenStreamsItsAnswer() throws Exception {
        HttpResponse<String> response = ask("""
                {"messages":[{"role":"user","content":"What does {} mean in Java?"}]}""");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).containsSubsequence(
                "event:agent", "coding", "event:token", "An empty ", "event:token", "block.", "event:done");
    }

    @Test
    void reportsAnErrorWhenTheModelFails() throws Exception {
        modelIsBroken = true;
        String body = ask("""
                {"messages":[{"role":"user","content":"Hi"}]}""").body();
        assertThat(body).contains("event:error").doesNotContain("event:done");
    }

    @Test
    void rejectsAnEmptyConversation() throws Exception {
        assertThat(ask("{\"messages\":[]}").statusCode()).isEqualTo(400);
    }

    private HttpResponse<String> ask(String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/internal/agent/stream"))
                .version(HttpClient.Version.HTTP_1_1)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** The router asks without streaming and the specialist asks with streaming, which tells the two calls apart. */
    private static HttpServer startOllama() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/chat", exchange -> {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                boolean streaming = request.replace(" ", "").contains("\"stream\":true");
                String reply = streaming
                        ? line("An empty ", false) + line("block.", false) + line("", true)
                        : line("coding", true);
                byte[] body = reply.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", streaming ? "application/x-ndjson" : "application/json");
                exchange.sendResponseHeaders(modelIsBroken ? 500 : 200, body.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String line(String content, boolean done) {
        return """
                {"model":"test","created_at":"2026-01-01T00:00:00Z","message":{"role":"assistant","content":"%s"},"done":%s%s}
                """.formatted(content, done, done ? ",\"done_reason\":\"stop\"" : "");
    }
}
