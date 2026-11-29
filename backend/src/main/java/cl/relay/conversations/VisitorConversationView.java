package cl.relay.conversations;

import java.time.Instant;
import java.util.UUID;

/** A conversation as its visitor sees it; unread counts members' messages after the visitor's read pointer. */
public record VisitorConversationView(
        UUID id, UUID teamId, String teamName, ConversationStatus status, Instant createdAt, int unread) {}
