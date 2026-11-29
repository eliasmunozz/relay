package cl.relay.conversations;

public enum SenderType {
    CONTACT,
    MEMBER,
    /** The site's AI assistant; the message keeps the assistant's name it had when it was sent. */
    AI,
    SYSTEM
}
