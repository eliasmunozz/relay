package cl.relay.members;

/** A member created directly, with a temporary password (ignored when the email already has an account). */
public record NewMember(String name, String email, Role role, String password) {}
