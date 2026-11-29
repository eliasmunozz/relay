package cl.relay.conversations;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A conversation in the panel's lists. {@code unread}: contact messages after the members' read pointer. */
public record ConversationView(
        UUID id,
        UUID channelId,
        UUID siteId,
        UUID teamId,
        ConversationStatus status,
        @Nullable UUID assignedMemberId,
        @Nullable String assignedMemberName,
        ContactView contact,
        @Nullable MessageView lastMessage,
        int unread,
        Instant lastMessageAt,
        Instant createdAt,
        @Nullable Instant closedAt) {}
