package cl.relay.conversations;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What the AI assistant may do with a conversation in status AI: read it, answer and hand it off to people. Every
 * method binds the organization itself and runs outside a transaction (it opens its own).
 */
public interface AssistantConversations {

    /** A message of the transcript the model reads (contact and AI messages; system notes are left out). */
    record Turn(SenderType senderType, String body) {}

    /**
     * A conversation the assistant should answer.
     *
     * @param lastContactMessageId the visitor message being answered (the newest one)
     * @param aiReplies AI messages since the last system note (a hand-off or a member taking it resets the count)
     * @param transcript the latest contact and AI messages, oldest first (at most 30)
     */
    record Pending(
            UUID conversationId,
            UUID siteId,
            UUID teamId,
            UUID lastContactMessageId,
            int aiReplies,
            List<Turn> transcript) {}

    /** The conversation when it is in status AI and its newest non-system message is from the contact; else null. */
    @Nullable
    Pending pending(UUID organizationId, UUID conversationId);

    /**
     * Posts the assistant's reply, only while the conversation is still in status AI and no newer contact message
     * arrived after {@code answering} (that newer message gets its own reply). Returns whether it was posted.
     */
    boolean reply(UUID organizationId, UUID conversationId, UUID answering, String assistantName, String text);

    /**
     * Back to the area's queue ("no tomadas"), only from status AI: an optional farewell to the visitor from the
     * assistant, then a system note for members with the reason and summary. Returns whether it changed anything.
     */
    boolean handOff(
            UUID organizationId,
            UUID conversationId,
            String reason,
            @Nullable String summary,
            @Nullable String farewell,
            @Nullable String assistantName);

    /** Tells the visitor the assistant is writing (not stored). */
    void typing(UUID organizationId, UUID conversationId);
}
