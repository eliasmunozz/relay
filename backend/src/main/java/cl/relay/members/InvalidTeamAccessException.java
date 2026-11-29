package cl.relay.members;

/** An area or site that does not exist in the organization, or a site of another company than the area. */
public class InvalidTeamAccessException extends RuntimeException {

    public InvalidTeamAccessException() {
        super("Invalid team access");
    }
}
