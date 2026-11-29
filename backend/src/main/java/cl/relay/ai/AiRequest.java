package cl.relay.ai;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A call to the model. Untrusted text (what a visitor wrote) goes only in {@code messages}, never in {@code system}.
 *
 * @param requiredTool when set, the model must answer by calling this tool (structured output)
 */
public record AiRequest(
        AiModelTier tier,
        String system,
        List<AiMessage> messages,
        List<AiTool> tools,
        @Nullable String requiredTool,
        int maxTokens) {

    public static AiRequest text(AiModelTier tier, String system, List<AiMessage> messages, int maxTokens) {
        return new AiRequest(tier, system, messages, List.of(), null, maxTokens);
    }
}
