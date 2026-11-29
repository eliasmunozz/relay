package cl.relay.ai;

/**
 * Which configured model a call uses: {@code FAST} for classification and short tasks, {@code SMART} for what a
 * visitor or an owner reads ({@code relay.ai.model.fast} and {@code relay.ai.model.smart}).
 */
public enum AiModelTier {
    FAST,
    SMART
}
