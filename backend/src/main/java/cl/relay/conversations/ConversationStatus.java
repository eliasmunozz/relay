package cl.relay.conversations;

public enum ConversationStatus {
    /** In the area's queue: "no tomadas". */
    WAITING,
    /** The site's AI assistant is answering; members of the area see it and taking it (or replying) stops the AI. */
    AI,
    ASSIGNED,
    CLOSED
}
