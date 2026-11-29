package cl.relay.members;

public class AlreadyMemberException extends RuntimeException {

    public AlreadyMemberException() {
        super("Already a member of the organization");
    }
}
