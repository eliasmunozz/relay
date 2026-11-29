package cl.relay.conversations.internal;

import cl.relay.conversations.ContactView;
import cl.relay.conversations.ConversationStatus;
import cl.relay.conversations.ConversationView;
import cl.relay.conversations.MessageView;
import cl.relay.conversations.SenderType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * SQL shared by the visitor and member sides. Runs with the organization bound (RLS) and every query also names it.
 */
@Component
public class ConversationStore {

    /** Conversation row plus contact, assignee name, last message and unread count for members. */
    private static final String VIEW = """
            SELECT c.id, c.channel_id, c.site_id, c.team_id, c.status, c.assigned_member_id, au.name AS assigned_name,
                   c.last_message_at, c.created_at, c.closed_at, c.contact_id, c.contact_last_read_id,
                   ct.name AS contact_name, ct.email AS contact_email, ct.rut AS contact_rut,
                   lm.id AS lm_id, lm.sender_type AS lm_sender_type, lm.sender_member_id AS lm_sender_member_id,
                   lm.body AS lm_body, lm.created_at AS lm_created_at, lm.sender_label AS lm_sender_label,
                   lmu.name AS lm_member_name,
                   (SELECT count(*) FROM message u
                    WHERE u.conversation_id = c.id AND u.sender_type = 'CONTACT'
                      AND (c.agent_last_read_id IS NULL OR u.id > c.agent_last_read_id)) AS unread
            FROM conversation c
            JOIN contact ct ON ct.id = c.contact_id
            LEFT JOIN member am ON am.id = c.assigned_member_id
            LEFT JOIN app_user au ON au.id = am.user_id
            LEFT JOIN LATERAL (SELECT * FROM message m WHERE m.conversation_id = c.id ORDER BY m.id DESC LIMIT 1) lm
                   ON true
            LEFT JOIN member lmm ON lmm.id = lm.sender_member_id
            LEFT JOIN app_user lmu ON lmu.id = lmm.user_id
            WHERE c.organization_id = :organizationId
            """;

    private static final String MESSAGES = """
            SELECT m.id, m.conversation_id, m.sender_type, m.sender_member_id, m.body, m.created_at,
                   CASE m.sender_type WHEN 'MEMBER' THEN u.name WHEN 'CONTACT' THEN ct.name
                        WHEN 'AI' THEN m.sender_label END AS sender_name
            FROM message m
            JOIN conversation c ON c.id = m.conversation_id
            JOIN contact ct ON ct.id = c.contact_id
            LEFT JOIN member mm ON mm.id = m.sender_member_id
            LEFT JOIN app_user u ON u.id = mm.user_id
            WHERE m.organization_id = :organizationId AND m.conversation_id = :conversationId
            """;

    /** Page size when catching up or opening a conversation. */
    public static final int MESSAGE_PAGE = 200;

    private final JdbcClient jdbc;

    ConversationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Conversations matching {@code condition} (SQL over alias {@code c}), most recent activity first. */
    public List<ConversationView> views(UUID organizationId, String condition, Map<String, ?> params, int limit) {
        return jdbc.sql(VIEW + " AND (" + condition + ") ORDER BY c.last_message_at DESC, c.id DESC LIMIT " + limit)
                .param("organizationId", organizationId)
                .params(params)
                .query((rs, row) -> view(rs))
                .list();
    }

    public Optional<ConversationView> view(UUID organizationId, UUID conversationId) {
        return jdbc.sql(VIEW + " AND c.id = :conversationId")
                .param("organizationId", organizationId)
                .param("conversationId", conversationId)
                .query((rs, row) -> view(rs))
                .optional();
    }

    /** Messages after {@code after} (or the latest page when null), oldest first. */
    public List<MessageView> messages(UUID organizationId, UUID conversationId, @Nullable UUID after) {
        if (after != null) {
            return jdbc.sql(MESSAGES + " AND m.id > :after ORDER BY m.id LIMIT " + MESSAGE_PAGE)
                    .param("organizationId", organizationId)
                    .param("conversationId", conversationId)
                    .param("after", after)
                    .query((rs, row) -> message(rs))
                    .list();
        }
        List<MessageView> latest = new ArrayList<>(jdbc.sql(MESSAGES + " ORDER BY m.id DESC LIMIT " + MESSAGE_PAGE)
                .param("organizationId", organizationId)
                .param("conversationId", conversationId)
                .query((rs, row) -> message(rs))
                .list());
        Collections.reverse(latest);
        return latest;
    }

    public MessageView insertMessage(
            UUID organizationId, UUID conversationId, SenderType sender, @Nullable UUID memberId, String body) {
        return insert(organizationId, conversationId, sender, memberId, null, body);
    }

    /** A message of the site's AI assistant; it keeps the {@code label} (the assistant's name) it had when sent. */
    public MessageView insertAiMessage(UUID organizationId, UUID conversationId, String label, String body) {
        return insert(organizationId, conversationId, SenderType.AI, null, label, body);
    }

    private MessageView insert(
            UUID organizationId,
            UUID conversationId,
            SenderType sender,
            @Nullable UUID memberId,
            @Nullable String label,
            String body) {
        UUID id = jdbc.sql("""
                        INSERT INTO message (organization_id, conversation_id, sender_type, sender_member_id,
                                             sender_label, body)
                        VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                        """)
                .params(organizationId, conversationId, sender.name(), memberId, label, body)
                .query(UUID.class)
                .single();
        jdbc.sql("UPDATE conversation SET last_message_at = now() WHERE organization_id = ? AND id = ?")
                .params(organizationId, conversationId)
                .update();
        return jdbc.sql(MESSAGES + " AND m.id = :id")
                .param("organizationId", organizationId)
                .param("conversationId", conversationId)
                .param("id", id)
                .query((rs, row) -> message(rs))
                .single();
    }

    /** Moves a read pointer forward only, and only to a message of the conversation. */
    public void markRead(UUID organizationId, UUID conversationId, UUID messageId, boolean byContact) {
        String column = byContact ? "contact_last_read_id" : "agent_last_read_id";
        jdbc.sql(
                        "UPDATE conversation SET " + column + " = :messageId"
                                + " WHERE organization_id = :organizationId AND id = :conversationId"
                                + " AND (" + column + " IS NULL OR " + column + " < :messageId)"
                                + " AND EXISTS (SELECT 1 FROM message WHERE conversation_id = :conversationId AND id = :messageId)")
                .param("organizationId", organizationId)
                .param("conversationId", conversationId)
                .param("messageId", messageId)
                .update();
    }

    private static ConversationView view(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        MessageView last = rs.getObject("lm_id", UUID.class) == null
                ? null
                : new MessageView(
                        rs.getObject("lm_id", UUID.class),
                        id,
                        SenderType.valueOf(rs.getString("lm_sender_type")),
                        rs.getObject("lm_sender_member_id", UUID.class),
                        switch (SenderType.valueOf(rs.getString("lm_sender_type"))) {
                            case MEMBER -> rs.getString("lm_member_name");
                            case CONTACT -> rs.getString("contact_name");
                            case AI -> rs.getString("lm_sender_label");
                            case SYSTEM -> null;
                        },
                        rs.getString("lm_body"),
                        instant(rs, "lm_created_at"));
        return new ConversationView(
                id,
                rs.getObject("channel_id", UUID.class),
                rs.getObject("site_id", UUID.class),
                rs.getObject("team_id", UUID.class),
                ConversationStatus.valueOf(rs.getString("status")),
                rs.getObject("assigned_member_id", UUID.class),
                rs.getString("assigned_name"),
                new ContactView(
                        rs.getObject("contact_id", UUID.class),
                        rs.getString("contact_name"),
                        rs.getString("contact_email"),
                        rs.getString("contact_rut")),
                last,
                rs.getInt("unread"),
                instant(rs, "last_message_at"),
                instant(rs, "created_at"),
                instant(rs, "closed_at"));
    }

    private static MessageView message(ResultSet rs) throws SQLException {
        return new MessageView(
                rs.getObject("id", UUID.class),
                rs.getObject("conversation_id", UUID.class),
                SenderType.valueOf(rs.getString("sender_type")),
                rs.getObject("sender_member_id", UUID.class),
                rs.getString("sender_name"),
                rs.getString("body"),
                instant(rs, "created_at"));
    }

    private static @Nullable Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
