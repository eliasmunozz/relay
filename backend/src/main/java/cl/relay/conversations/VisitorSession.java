package cl.relay.conversations;

import java.util.UUID;

/** An authenticated visitor: the token's contact, in the token's channel. */
public record VisitorSession(UUID organizationId, UUID channelId, UUID contactId, UUID tokenId) {}
