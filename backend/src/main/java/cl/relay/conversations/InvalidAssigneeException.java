package cl.relay.conversations;

/** The member chosen to hold a conversation is not active or does not cover its area on its site. */
public class InvalidAssigneeException extends RuntimeException {

    public InvalidAssigneeException() {
        super("The member cannot hold this conversation");
    }
}
