package io.github.kpandey15.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs the real service against a real MongoDB. Only agent-service is faked. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChatFlowTest {

    private static final String GOOD_REPLY = """
            event:agent
            data:{"agent":"coding"}

            event:token
            data:{"text":"Hello\\n"}

            event:token
            data:{"text":" world"}

            event:done
            data:{}

            """;

    private static final GenericContainer<?> MONGO = new GenericContainer<>("mongo:8").withExposedPorts(27017);
    private static final HttpServer AGENT_SERVICE;
    private static volatile String agentReply;
    private static volatile String lastAgentRequest;

    static {
        MONGO.start();
        try {
            AGENT_SERVICE = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        AGENT_SERVICE.createContext("/internal/agent/stream", exchange -> {
            lastAgentRequest = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = agentReply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        AGENT_SERVICE.start();
    }

    @Value("${local.server.port}")
    private int port;
    @Autowired
    private JsonMapper json;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("JWT_SECRET", () -> "test-secret-that-is-at-least-32-characters");
        registry.add("MONGODB_URI", () -> "mongodb://" + MONGO.getHost() + ":" + MONGO.getMappedPort(27017) + "/test");
        registry.add("AGENT_SERVICE_URL", () -> "http://localhost:" + AGENT_SERVICE.getAddress().getPort());
    }

    @BeforeEach
    void healthyAgent() {
        agentReply = GOOD_REPLY;
    }

    @AfterAll
    static void stop() {
        AGENT_SERVICE.stop(0);
        MONGO.stop();
    }

    @Test
    void streamsAReplyAndSavesBothSides() throws Exception {
        String token = signUp();
        String id = startConversation(token);

        HttpResponse<String> stream = post("/api/conversations/" + id + "/messages", token, Map.of("content", "Hi there"));

        assertThat(stream.statusCode()).isEqualTo(200);
        assertThat(stream.body()).contains("event:agent", "event:token", "event:done");
        assertThat(json.readTree(lastAgentRequest).path("messages").get(0).path("content").asString())
                .isEqualTo("Hi there");

        JsonNode saved = json.readTree(get("/api/conversations/" + id + "/messages", token).body());
        assertThat(saved.size()).isEqualTo(2);
        assertThat(saved.get(0).path("role").asString()).isEqualTo("user");
        assertThat(saved.get(1).path("content").asString()).isEqualTo("Hello\n world");
        assertThat(saved.get(1).path("agent").asString()).isEqualTo("coding");

        JsonNode list = json.readTree(get("/api/conversations", token).body());
        assertThat(list.get(0).path("title").asString()).isEqualTo("Hi there");
    }

    @Test
    void reportsAnErrorAndSavesNoAnswerWhenTheAgentStopsHalfway() throws Exception {
        agentReply = GOOD_REPLY.substring(0, GOOD_REPLY.indexOf("event:done"));
        String token = signUp();
        String id = startConversation(token);

        String stream = post("/api/conversations/" + id + "/messages", token, Map.of("content", "Hi")).body();

        assertThat(stream).contains("event:error").doesNotContain("event:done");
        assertThat(json.readTree(get("/api/conversations/" + id + "/messages", token).body()).size()).isEqualTo(1);
    }

    @Test
    void hidesConversationsFromOtherUsers() throws Exception {
        String id = startConversation(signUp());
        String stranger = signUp();

        assertThat(get("/api/conversations/" + id + "/messages", stranger).statusCode()).isEqualTo(404);
        assertThat(post("/api/conversations/" + id + "/messages", stranger, Map.of("content", "Hi")).statusCode())
                .isEqualTo(404);
    }

    @Test
    void requiresLogin() throws Exception {
        assertThat(get("/api/conversations", null).statusCode()).isEqualTo(401);
    }

    @Test
    void allowsOneAccountPerEmailAndChecksThePassword() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        var account = Map.of("name", "Asha", "email", email, "password", "correct-horse");

        assertThat(post("/api/auth/register", null, account).statusCode()).isEqualTo(201);
        assertThat(post("/api/auth/register", null, account).statusCode()).isEqualTo(409);
        assertThat(login(email.toUpperCase(), "correct-horse")).isEqualTo(200);
        assertThat(login(email, "wrong-password")).isEqualTo(401);
        assertThat(login("nobody@example.com", "correct-horse")).isEqualTo(401);
    }

    @Test
    void rejectsShortPasswords() throws Exception {
        var account = Map.of("name", "Asha", "email", "short@example.com", "password", "short");
        assertThat(post("/api/auth/register", null, account).statusCode()).isEqualTo(400);
    }

    private int login(String email, String password) throws Exception {
        return post("/api/auth/login", null, Map.of("email", email, "password", password)).statusCode();
    }

    private String signUp() throws Exception {
        var account = Map.of("name", "Asha", "email", UUID.randomUUID() + "@example.com", "password", "correct-horse");
        return json.readTree(post("/api/auth/register", null, account).body()).path("token").asString();
    }

    private String startConversation(String token) throws Exception {
        return json.readTree(post("/api/conversations", token, Map.of()).body()).path("id").asString();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)), token);
    }

    private HttpResponse<String> post(String path, String token, Object body) throws Exception {
        return send(HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))), token);
    }

    private static HttpResponse<String> send(HttpRequest.Builder request, String token) throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
