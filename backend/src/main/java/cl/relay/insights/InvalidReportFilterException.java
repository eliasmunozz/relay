package cl.relay.insights;

/** A period or filter that cannot be used; the message is for the user. */
public class InvalidReportFilterException extends RuntimeException {

    public InvalidReportFilterException(String message) {
        super(message);
    }
}
