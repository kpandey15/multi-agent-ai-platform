package io.github.kpandey15.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewaySecurityTest {

    private static final String SECRET = "test-secret-that-is-at-least-32-characters";
    private static final HttpServer CHAT_SERVICE = startChatService();

    @Value("${local.server.port}")
    private int port;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("JWT_SECRET", () -> SECRET);
        registry.add("CHAT_SERVICE_URL", () -> "http://localhost:" + CHAT_SERVICE.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        CHAT_SERVICE.stop(0);
    }

    @Test
    void rejectsRequestsWithoutAToken() throws Exception {
        assertThat(get("/api/conversations", null).statusCode()).isEqualTo(401);
    }

    @Test
    void rejectsTokensSignedWithAnotherKey() throws Exception {
        String forged = token("another-secret-that-is-also-32-characters", Instant.now().plusSeconds(60));
        assertThat(get("/api/conversations", forged).statusCode()).isEqualTo(401);
    }

    @Test
    void rejectsExpiredTokens() throws Exception {
        String expired = token(SECRET, Instant.now().minusSeconds(600));
        assertThat(get("/api/conversations", expired).statusCode()).isEqualTo(401);
    }

    @Test
    void forwardsRequestsWithAValidToken() throws Exception {
        HttpResponse<String> response = get("/api/conversations", token(SECRET, Instant.now().plusSeconds(60)));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("from chat-service");
    }

    @Test
    void allowsLoginWithoutAToken() throws Exception {
        HttpRequest login = HttpRequest.newBuilder(uri("/api/auth/login"))
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        assertThat(send(login).statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return send(request.build());
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String token(String secret, Instant expiresAt) throws Exception {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader(JWSAlgorithm.HS256),
                new JWTClaimsSet.Builder().subject("user-1").expirationTime(Date.from(expiresAt)).build());
        jwt.sign(new MACSigner(secret));
        return jwt.serialize();
    }

    private static HttpServer startChatService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                byte[] body = "from chat-service".getBytes();
                exchange.sendResponseHeaders(200, body.length);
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
}
