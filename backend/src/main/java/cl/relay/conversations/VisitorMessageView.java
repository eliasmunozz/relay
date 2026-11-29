package cl.relay.conversations;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record VisitorMessageView(
        UUID id,
        UUID conversationId,
        SenderType senderType,
        @Nullable String senderName,
        String body,
        Instant createdAt) {}
