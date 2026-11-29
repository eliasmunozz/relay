package cl.relay.members;

/** Accepting an invitation for an existing account: the password did not match (or the account is locked). */
public class InvitationCredentialsException extends RuntimeException {

    public InvitationCredentialsException() {
        super("Wrong credentials");
    }
}
