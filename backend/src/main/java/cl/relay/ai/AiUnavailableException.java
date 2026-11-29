package cl.relay.ai;

/** AI cannot be used right now for this organization; callers fall back to people. */
public class AiUnavailableException extends RuntimeException {

    public enum Reason {
        /** The server has no API key. */
        NOT_CONFIGURED,
        /** The platform admin has not enabled AI for this organization. */
        DISABLED,
        /** The organization spent its monthly tokens. */
        LIMIT_REACHED,
        /** The API failed, timed out or answered something unusable. */
        API_ERROR
    }

    private final Reason reason;

    public AiUnavailableException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public AiUnavailableException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
