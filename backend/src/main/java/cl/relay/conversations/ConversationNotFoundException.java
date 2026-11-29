package cl.relay.conversations;

/** Unknown, or not visible to whoever asks (same answer, so ids of others' conversations reveal nothing). */
public class ConversationNotFoundException extends RuntimeException {

    public ConversationNotFoundException() {
        super("Conversation not found");
    }
}
