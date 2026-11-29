package cl.relay.members;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Access to an area: the whole area (no site) or the area on one site only. */
public record TeamAccessEntry(UUID teamId, @Nullable UUID siteId) {}
