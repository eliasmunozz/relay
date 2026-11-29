package cl.relay.members;

/** The link carries the raw token, which is not stored: it can only be shown now. */
public record InvitationCreated(InvitationView invitation, String link) {}
