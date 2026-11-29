package cl.relay.users;

/** Invalid form input found by a service (password rules, a wrong current password); {@code field} names the field to mark. */
public class InvalidFieldException extends RuntimeException {

    private final String field;

    public InvalidFieldException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
