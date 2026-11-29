package cl.relay.assistant;

import java.util.List;
import java.util.UUID;

/** The assistant of a site as the owner configured it; the defaults when the site has none yet. */
public record AssistantSettings(
        UUID siteId,
        boolean enabled,
        String name,
        String instructions,
        String knowledge,
        List<UUID> teamIds,
        AssistantMode mode,
        int maxReplies) {}
