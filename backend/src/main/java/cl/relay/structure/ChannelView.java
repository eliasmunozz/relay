package cl.relay.structure;

import java.util.List;
import java.util.UUID;

/** A web chat channel with its settings; {@code snippet} is what the store pastes in its pages. */
public record ChannelView(
        UUID id,
        UUID siteId,
        UUID companyId,
        String name,
        String publicKey,
        String welcomeMessage,
        FieldMode nameField,
        FieldMode emailField,
        FieldMode rutField,
        List<String> allowedOrigins,
        boolean enabled,
        List<UUID> teamIds,
        String snippet) {}
