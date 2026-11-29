package cl.relay.assistant;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The owner's form, as sent: every field is checked by {@link Assistants#update}, which reports each problem by field.
 * {@code mode} arrives as text so that an unknown value is a field error and not a malformed request.
 */
public record AssistantUpdate(
        @Nullable Boolean enabled,
        @Nullable String name,
        @Nullable String instructions,
        @Nullable String knowledge,
        @Nullable List<UUID> teamIds,
        @Nullable String mode,
        @Nullable Integer maxReplies) {}
