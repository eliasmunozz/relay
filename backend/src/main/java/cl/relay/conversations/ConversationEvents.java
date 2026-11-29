package cl.relay.conversations;

import java.util.UUID;

/** Published inside the transaction that made the change; listeners act after commit. */
public final class ConversationEvents {

    private ConversationEvents() {}

    /** A new message. {@code conversation} is the state after it (for the panel lists). */
    public record MessagePosted(UUID organizationId, ConversationView conversation, MessageView message) {}

    /** Status or assignment changed, or read pointers moved. */
    public record ConversationChanged(UUID organizationId, ConversationView conversation) {}

    /** The AI assistant started drafting a reply: the visitor sees "escribiendo…". Not stored. */
    public record AssistantTyping(UUID organizationId, UUID conversationId) {}
}
