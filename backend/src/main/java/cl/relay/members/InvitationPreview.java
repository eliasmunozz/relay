package cl.relay.members;

/** What the invitation page shows before accepting. */
public record InvitationPreview(String organizationName, String email, Role role, boolean existingUser) {}
