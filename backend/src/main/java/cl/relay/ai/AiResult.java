package cl.relay.ai;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The model's answer: its text (may be empty when it only called a tool) and the tool call, if any.
 *
 * @param stopReason as the API reports it ({@code end_turn}, {@code tool_use}, {@code max_tokens}...)
 */
public record AiResult(
        String text, @Nullable ToolCall toolCall, String model, int inputTokens, int outputTokens, String stopReason) {

    /** @param input the tool input as parsed JSON (strings, numbers, booleans, lists and maps) */
    public record ToolCall(String name, Map<String, Object> input) {}
}
