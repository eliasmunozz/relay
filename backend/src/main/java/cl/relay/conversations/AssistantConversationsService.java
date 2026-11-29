package cl.relay.conversations;

import cl.relay.conversations.ConversationEvents.AssistantTyping;
import cl.relay.conversations.ConversationEvents.MessagePosted;
import cl.relay.conversations.internal.ConversationStore;
import cl.relay.tenancy.TenantContext;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The assistant's side of a conversation in status AI: what it reads, what it posts, and when it hands the conversation
 * to people. Each method binds the organization itself and opens its own transaction, since the assistant module calls
 * them from its background work.
 */
@Service
class AssistantConversationsService implements AssistantConversations {

    /** The name of an assistant with a blank one (the settings do not allow that; this only guards the data). */
    private static final String DEFAULT_NAME = "relAI";

    private static final int NAME_LENGTH = 60;
    private static final int REASON_LENGTH = 300;
    private static final int SUMMARY_LENGTH = 600;
    private static final int TRANSCRIPT_TURNS = 30;

    private final JdbcClient jdbc;
    private final ConversationStore store;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;

    AssistantConversationsService(
            JdbcClient jdbc,
            ConversationStore store,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.store = store;
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public @Nullable Pending pending(UUID organizationId, UUID conversationId) {
        return TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    Head head = jdbc.sql("""
                            SELECT c.site_id, c.team_id, c.status, lm.id AS last_id, lm.sender_type AS last_sender
                            FROM conversation c
                            LEFT JOIN LATERAL (SELECT m.id, m.sender_type FROM message m
                                               WHERE m.organization_id = c.organization_id
                                                 AND m.conversation_id = c.id AND m.sender_type <> 'SYSTEM'
                                               ORDER BY m.id DESC LIMIT 1) lm ON true
                            WHERE c.organization_id = ? AND c.id = ?
                            """)
                            .params(organizationId, conversationId)
                            .query((rs, row) -> new Head(
                                    rs.getObject("site_id", UUID.class),
                                    rs.getObject("team_id", UUID.class),
                                    ConversationStatus.valueOf(rs.getString("status")),
                                    rs.getObject("last_id", UUID.class),
                                    rs.getString("last_sender")))
                            .optional()
                            .orElse(null);
                    // Only the visitor's newest message is answered: nothing to do while the AI spoke last
                    if (head == null
                            || head.status() != ConversationStatus.AI
                            || head.lastId() == null
                            || !SenderType.CONTACT.name().equals(head.lastSender())) {
                        return null;
                    }
                    long replies = jdbc.sql("""
                            SELECT count(*) FROM message m
                            WHERE m.organization_id = ? AND m.conversation_id = ? AND m.sender_type = 'AI'
                              AND NOT EXISTS (SELECT 1 FROM message s
                                              WHERE s.organization_id = m.organization_id
                                                AND s.conversation_id = m.conversation_id
                                                AND s.sender_type = 'SYSTEM' AND s.id > m.id)
                            """)
                            .params(organizationId, conversationId)
                            .query(Long.class)
                            .single();
                    List<Turn> transcript = jdbc.sql("""
                            SELECT t.sender_type, t.body FROM (
                                SELECT m.id, m.sender_type, m.body FROM message m
                                WHERE m.organization_id = ? AND m.conversation_id = ?
                                  AND m.sender_type IN ('CONTACT', 'AI')
                                ORDER BY m.id DESC LIMIT %d
                            ) t ORDER BY t.id
                            """.formatted(TRANSCRIPT_TURNS))
                            .params(organizationId, conversationId)
                            .query((rs, row) ->
                                    new Turn(SenderType.valueOf(rs.getString("sender_type")), rs.getString("body")))
                            .list();
                    return new Pending(
                            conversationId,
                            head.siteId(),
                            head.teamId(),
                            head.lastId(),
                            Math.toIntExact(replies),
                            transcript);
                }));
    }

    @Override
    public boolean reply(UUID organizationId, UUID conversationId, UUID answering, String assistantName, String text) {
        String body = clip(text, WidgetConversations.MAX_MESSAGE_LENGTH);
        if (body.isEmpty()) {
            return false;
        }
        String label = label(assistantName);
        return TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    if (!attendedByAi(organizationId, conversationId)) {
                        return false;
                    }
                    // The visitor wrote again meanwhile (that message gets its own reply), or another run already
                    // answered
                    // this one (two quick messages start two runs; the row lock above puts them in line)
                    boolean newer = jdbc.sql("""
                            SELECT EXISTS (SELECT 1 FROM message
                                           WHERE organization_id = ? AND conversation_id = ?
                                             AND sender_type IN ('CONTACT', 'AI') AND id > ?)
                            """)
                            .params(organizationId, conversationId, answering)
                            .query(Boolean.class)
                            .single();
                    if (newer) {
                        return false;
                    }
                    MessageView message = store.insertAiMessage(organizationId, conversationId, label, body);
                    announce(organizationId, conversationId, message);
                    return true;
                }));
    }

    @Override
    public boolean handOff(
            UUID organizationId,
            UUID conversationId,
            String reason,
            @Nullable String summary,
            @Nullable String farewell,
            @Nullable String assistantName) {
        String motive = clip(reason, REASON_LENGTH);
        String recap = clip(summary, SUMMARY_LENGTH);
        String note = "La IA derivó la conversación. Motivo: "
                + (motive.isEmpty() ? "No indicado." : motive)
                + (recap.isEmpty() ? "" : " Resumen: " + recap);
        String goodbye = clip(farewell, WidgetConversations.MAX_MESSAGE_LENGTH);
        String label = label(assistantName);
        return TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    if (!attendedByAi(organizationId, conversationId)) {
                        return false;
                    }
                    jdbc.sql("""
                            UPDATE conversation SET status = 'WAITING', assigned_member_id = NULL
                            WHERE organization_id = ? AND id = ? AND status = 'AI'
                            """).params(organizationId, conversationId).update();
                    if (!goodbye.isEmpty()) {
                        announce(
                                organizationId,
                                conversationId,
                                store.insertAiMessage(organizationId, conversationId, label, goodbye));
                    }
                    announce(
                            organizationId,
                            conversationId,
                            store.insertMessage(organizationId, conversationId, SenderType.SYSTEM, null, note));
                    return true;
                }));
    }

    @Override
    public void typing(UUID organizationId, UUID conversationId) {
        events.publishEvent(new AssistantTyping(organizationId, conversationId));
    }

    /**
     * Locks the conversation and tells whether it is still in status AI: a member taking it or a hand-off that landed
     * first is seen here, so the assistant does not answer a conversation it no longer has.
     */
    private boolean attendedByAi(UUID organizationId, UUID conversationId) {
        ConversationStatus current = jdbc.sql("""
                        SELECT status FROM conversation WHERE organization_id = ? AND id = ? FOR UPDATE
                        """)
                .params(organizationId, conversationId)
                .query((rs, row) -> ConversationStatus.valueOf(rs.getString("status")))
                .optional()
                .orElse(null);
        return current == ConversationStatus.AI;
    }

    /** Announces a new message with the conversation's state after it (after commit, by the publisher). */
    private void announce(UUID organizationId, UUID conversationId, MessageView message) {
        events.publishEvent(new MessagePosted(
                organizationId, store.view(organizationId, conversationId).orElseThrow(), message));
    }

    private static String label(@Nullable String assistantName) {
        String name = clip(assistantName, NAME_LENGTH);
        return name.isEmpty() ? DEFAULT_NAME : name;
    }

    /** The text stripped and cut to {@code max} characters (empty for null). */
    private static String clip(@Nullable String text, int max) {
        String stripped = text == null ? "" : text.strip();
        return stripped.length() <= max ? stripped : stripped.substring(0, max).strip();
    }

    /** A conversation's state for the assistant: its area, status and newest non-system message. */
    private record Head(
            UUID siteId,
            UUID teamId,
            ConversationStatus status,
            @Nullable UUID lastId,
            @Nullable String lastSender) {}
}
