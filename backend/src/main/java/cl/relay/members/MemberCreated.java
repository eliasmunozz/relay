package cl.relay.members;

/** {@code existingUser}: the email already had an account, which was only added as member. */
public record MemberCreated(MemberView member, boolean existingUser) {}
