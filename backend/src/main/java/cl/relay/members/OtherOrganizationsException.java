package cl.relay.members;

/** The user also belongs to other organizations, so an organization admin may not set their password. */
public class OtherOrganizationsException extends RuntimeException {

    public OtherOrganizationsException() {
        super("User belongs to other organizations");
    }
}
