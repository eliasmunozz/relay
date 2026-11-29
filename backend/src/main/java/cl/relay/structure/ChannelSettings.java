package cl.relay.structure;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the channel form sends. Null lists count as empty; any other null is a form error. */
public record ChannelSettings(
        @Nullable String name,
        @Nullable String welcomeMessage,
        @Nullable FieldMode nameField,
        @Nullable FieldMode emailField,
        @Nullable FieldMode rutField,
        @Nullable List<String> allowedOrigins,
        @Nullable Boolean enabled,
        @Nullable List<UUID> teamIds) {}
