package cl.relay.members;

/** The actor's role does not allow this action on this member or role. */
public class MemberActionForbiddenException extends RuntimeException {

    public MemberActionForbiddenException(String message) {
        super(message);
    }
}
