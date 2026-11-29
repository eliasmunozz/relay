package cl.relay.assistant;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The unsaved form and a short conversation to try it on. {@code messages} are oldest first and the last one is the
 * visitor's; {@code role} is CONTACT or AI.
 */
public record AssistantTestRequest(
        @Nullable String name,
        @Nullable String instructions,
        @Nullable String knowledge,
        @Nullable List<Message> messages) {

    public record Message(@Nullable String role, @Nullable String text) {}
}
