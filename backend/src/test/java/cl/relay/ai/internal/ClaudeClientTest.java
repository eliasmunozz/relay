package cl.relay.ai.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.ai.AiMessage;
import cl.relay.ai.AiModelTier;
import cl.relay.ai.AiRequest;
import cl.relay.ai.AiResult;
import cl.relay.ai.AiTool;
import cl.relay.ai.AiUnavailableException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The HTTP contract with the Messages API, against a local server that plays the API. */
class ClaudeClientTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final AtomicReference<String> sentBody = new AtomicReference<>();
    private final AtomicReference<String> sentKey = new AtomicReference<>();
    private HttpServer server;
    private volatile int status = 200;
    private volatile String answer = "{}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            sentBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            sentKey.set(exchange.getRequestHeaders().getFirst("x-api-key"));
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsTheRequestAndReadsTextToolCallAndUsage() {
        answer = """
                {"model":"claude-haiku-5-5","stop_reason":"tool_use",
                 "content":[{"type":"text","text":" Listo "},
                            {"type":"tool_use","id":"t1","name":"classify","input":{"category":"Despacho","products":["Carpa"]}}],
                 "usage":{"input_tokens":321,"output_tokens":45}}
                """;
        AiTool tool = new AiTool("classify", "Clasifica", Map.of("type", "object"));
        AiRequest request = new AiRequest(
                AiModelTier.FAST,
                "Instrucciones",
                List.of(AiMessage.user("Hola"), AiMessage.assistant("¿Sí?")),
                List.of(tool),
                "classify",
                200);

        AiResult result = client("secret-key").send("claude-haiku-5-5", request);

        assertThat(result.text()).isEqualTo("Listo");
        assertThat(result.toolCall())
                .isEqualTo(new AiResult.ToolCall(
                        "classify", Map.of("category", "Despacho", "products", List.of("Carpa"))));
        assertThat(result.inputTokens()).isEqualTo(321);
        assertThat(result.outputTokens()).isEqualTo(45);
        assertThat(result.stopReason()).isEqualTo("tool_use");

        JsonNode body = json.readTree(sentBody.get());
        assertThat(sentKey.get()).isEqualTo("secret-key");
        assertThat(body.path("model").asString()).isEqualTo("claude-haiku-5-5");
        assertThat(body.path("max_tokens").asInt()).isEqualTo(200);
        assertThat(body.path("system").asString()).isEqualTo("Instrucciones");
        assertThat(body.path("messages").get(1).path("role").asString()).isEqualTo("assistant");
        assertThat(body.path("tools").get(0).path("input_schema").path("type").asString())
                .isEqualTo("object");
        assertThat(body.path("tool_choice").path("name").asString()).isEqualTo("classify");
    }

    @Test
    void anErrorStatusBecomesUnavailable() {
        status = 529;
        answer = "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}";

        assertThatThrownBy(() -> client("secret-key").send("claude-haiku-5-5", simple()))
                .isInstanceOfSatisfying(
                        AiUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(AiUnavailableException.Reason.API_ERROR));
    }

    @Test
    void withoutAKeyItSendsNothing() {
        ClaudeClient client = client("");

        assertThat(client.configured()).isFalse();
        assertThatThrownBy(() -> client.send("claude-haiku-5-5", simple())).isInstanceOf(AiUnavailableException.class);
        assertThat(sentBody.get()).isNull();
    }

    private ClaudeClient client(String key) {
        return new ClaudeClient(
                json, key, "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(5));
    }

    private static AiRequest simple() {
        return AiRequest.text(AiModelTier.FAST, "x", List.of(AiMessage.user("Hola")), 10);
    }
}
