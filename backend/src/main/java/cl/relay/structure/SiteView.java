package cl.relay.structure;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A site; {@code channel} is always null for agents. */
public record SiteView(
        UUID id,
        String name,
        @Nullable String url,
        @Nullable ChannelSummary channel) {}
