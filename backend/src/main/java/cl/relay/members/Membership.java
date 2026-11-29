package cl.relay.members;

import java.util.UUID;

/** An active member of an active organization: what a panel session acts as. */
public record Membership(UUID organizationId, String organizationName, UUID memberId, Role role) {}
