package cl.relay.conversations;

/** Someone else changed the conversation first (took, released or reassigned it). */
public class ConversationTakenException extends RuntimeException {

    public ConversationTakenException() {
        super("The conversation changed hands first");
    }
}
