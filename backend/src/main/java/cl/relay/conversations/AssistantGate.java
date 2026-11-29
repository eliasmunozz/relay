package cl.relay.conversations;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Whether the site's AI assistant takes a new (or reopened) conversation of this area right now. Implemented by the
 * assistant module, which depends on this one; called with the organization bound.
 */
public interface AssistantGate {

    /** The assistant's visible name when it would attend now, otherwise null (people attend). */
    @Nullable
    String attending(UUID organizationId, UUID siteId, UUID teamId);
}
