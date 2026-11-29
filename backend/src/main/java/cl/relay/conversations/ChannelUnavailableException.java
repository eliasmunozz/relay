package cl.relay.conversations;

/** Unknown public key, disabled channel or suspended organization: the widget shows nothing. */
public class ChannelUnavailableException extends RuntimeException {

    public ChannelUnavailableException() {
        super("Channel unavailable");
    }
}
