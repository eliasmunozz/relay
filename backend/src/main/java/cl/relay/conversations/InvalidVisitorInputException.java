package cl.relay.conversations;

/** Invalid widget form input; {@code field} names the field the widget marks. */
public class InvalidVisitorInputException extends RuntimeException {

    private final String field;

    public InvalidVisitorInputException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
