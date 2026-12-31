package io.github.kpandey15.chat.conversation;

import io.github.kpandey15.chat.AppProperties;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls agent-service and reads its reply as a stream of server-sent events. */
@Component
class AgentClient {

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final JsonMapper json;
    private final URI endpoint;

    AgentClient(JsonMapper json, AppProperties properties) {
        this.json = json;
        this.endpoint = URI.create(properties.agentServiceUrl() + "/internal/agent/stream");
    }

    /** Blocks until the reply ends. An exception from the listener stops the stream and frees the model. */
    void stream(List<Message> history, EventListener listener) throws IOException, InterruptedException {
        var turns = history.stream().map(m -> Map.of("role", m.role(), "content", m.content())).toList();
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("messages", turns))))
                .build();

        var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (var reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            if (response.statusCode() != 200) {
                throw new IOException("agent-service returned " + response.statusCode());
            }
            String event = "message";
            StringBuilder data = new StringBuilder();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.startsWith("event:")) {
                    event = line.substring(6).strip();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring(5));
                } else if (line.isEmpty() && !data.isEmpty()) {
                    listener.on(event, json.readTree(data.toString()));
                    event = "message";
                    data.setLength(0);
                }
            }
        }
    }

    interface EventListener {
        void on(String event, JsonNode data) throws IOException;
    }
}
