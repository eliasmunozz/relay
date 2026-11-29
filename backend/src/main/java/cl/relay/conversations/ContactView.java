package cl.relay.conversations;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Contact data as typed by the visitor: not verified. */
public record ContactView(
        UUID id,
        @Nullable String name,
        @Nullable String email,
        @Nullable String rut) {}
