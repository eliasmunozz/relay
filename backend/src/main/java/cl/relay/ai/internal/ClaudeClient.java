package cl.relay.ai.internal;

import cl.relay.ai.AiClient;
import cl.relay.ai.AiMessage;
import cl.relay.ai.AiRequest;
import cl.relay.ai.AiResult;
import cl.relay.ai.AiTool;
import cl.relay.ai.AiUnavailableException;
import cl.relay.ai.AiUnavailableException.Reason;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Messages API of Claude over plain HTTP (no SDK). The key comes from {@code relay.ai.api-key}
 * ({@code RELAY_AI_API_KEY}); without it {@link #configured()} is false and nothing is sent. Request and answer bodies
 * are never logged: they carry what visitors wrote.
 */
@Component
class ClaudeClient implements AiClient {

    private static final Logger log = LoggerFactory.getLogger(ClaudeClient.class);
    private static final String API_VERSION = "2023-06-01";

    private final RestClient http;
    private final JsonMapper json;
    private final boolean configured;

    ClaudeClient(
            JsonMapper json,
            @Value("${relay.ai.api-key:}") String apiKey,
            @Value("${relay.ai.base-url}") String baseUrl,
            @Value("${relay.ai.timeout}") Duration timeout) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        requests.setReadTimeout(timeout);
        this.http = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requests)
                .defaultHeader("x-api-key", apiKey)
                .defaultHeader("anthropic-version", API_VERSION)
                .build();
        this.json = json;
        this.configured = !apiKey.isBlank();
    }

    @Override
    public boolean configured() {
        return configured;
    }

    @Override
    public AiResult send(String model, AiRequest request) {
        if (!configured) {
            throw new AiUnavailableException(Reason.NOT_CONFIGURED, "No API key is configured");
        }
        JsonNode body;
        try {
            body = http.post()
                    .uri("/v1/messages")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload(model, request))
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            log.warn("Claude API answered {} ({})", e.getStatusCode().value(), errorType(e));
            throw new AiUnavailableException(Reason.API_ERROR, "The AI API answered " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            log.warn("Claude API call failed: {}", e.getClass().getSimpleName());
            throw new AiUnavailableException(Reason.API_ERROR, "The AI API could not be reached", e);
        }
        if (body == null) {
            throw new AiUnavailableException(Reason.API_ERROR, "The AI API answered nothing");
        }
        return result(model, body);
    }

    private Map<String, Object> payload(String model, AiRequest request) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("max_tokens", request.maxTokens());
        payload.put("system", request.system());
        payload.put(
                "messages",
                request.messages().stream().map(ClaudeClient::message).toList());
        if (!request.tools().isEmpty()) {
            payload.put(
                    "tools", request.tools().stream().map(ClaudeClient::tool).toList());
        }
        if (request.requiredTool() != null) {
            payload.put("tool_choice", Map.of("type", "tool", "name", request.requiredTool()));
        }
        return payload;
    }

    private static Map<String, Object> message(AiMessage message) {
        return Map.of("role", message.role() == AiMessage.Role.USER ? "user" : "assistant", "content", message.text());
    }

    private static Map<String, Object> tool(AiTool tool) {
        return Map.of("name", tool.name(), "description", tool.description(), "input_schema", tool.inputSchema());
    }

    private AiResult result(String model, JsonNode body) {
        StringBuilder text = new StringBuilder();
        AiResult.ToolCall toolCall = null;
        for (JsonNode block : body.path("content")) {
            String type = block.path("type").asString("");
            if (type.equals("text")) {
                text.append(block.path("text").asString(""));
            } else if (type.equals("tool_use") && toolCall == null) {
                Map<String, Object> input = json.convertValue(block.path("input"), new TypeReference<>() {});
                toolCall = new AiResult.ToolCall(block.path("name").asString(""), input);
            }
        }
        JsonNode usage = body.path("usage");
        return new AiResult(
                text.toString().strip(),
                toolCall,
                body.path("model").asString(model),
                usage.path("input_tokens").asInt(0),
                usage.path("output_tokens").asInt(0),
                body.path("stop_reason").asString(""));
    }

    private @Nullable String errorType(RestClientResponseException e) {
        try {
            return json.readTree(e.getResponseBodyAsString())
                    .path("error")
                    .path("type")
                    .asString(null);
        } catch (RuntimeException parseError) {
            return null;
        }
    }
}
