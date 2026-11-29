package cl.relay.insights;

/** The period has no analyzed conversations, so there is nothing to write about. */
public class NothingToReportException extends RuntimeException {

    public NothingToReportException() {
        super("No analyzed conversations in the period");
    }
}
