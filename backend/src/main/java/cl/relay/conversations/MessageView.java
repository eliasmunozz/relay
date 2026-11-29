package cl.relay.conversations;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A message as members see it. {@code senderName} is the member's name for member messages, the contact's (if known)
 * for contact messages, and the assistant's name for AI messages.
 */
public record MessageView(
        UUID id,
        UUID conversationId,
        SenderType senderType,
        @Nullable UUID senderMemberId,
        @Nullable String senderName,
        String body,
        Instant createdAt) {

    /**
     * What the visitor sees: no member ids, only the member's first name, and the assistant's name as it is. Contact
     * names are not sent back to the contact.
     */
    public VisitorMessageView forVisitor() {
        String name = switch (senderType) {
            case MEMBER -> senderName != null ? senderName.strip().split("\\s+")[0] : null;
            case AI -> senderName;
            case CONTACT, SYSTEM -> null;
        };
        return new VisitorMessageView(id, conversationId, senderType, name, body, createdAt);
    }
}
