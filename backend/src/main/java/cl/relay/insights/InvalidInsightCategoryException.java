package cl.relay.insights;

/** A category that cannot be saved; {@code field} names the form field and the message is for the user. */
public class InvalidInsightCategoryException extends RuntimeException {

    private final String field;

    public InvalidInsightCategoryException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
