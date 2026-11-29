package cl.relay.users;

/** A single-use link (password recovery, invitation) that does not exist, expired or was already used. */
public class LinkExpiredException extends RuntimeException {

    public LinkExpiredException() {
        super("Link expired or already used");
    }
}
