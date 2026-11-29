package cl.relay.conversations;

import cl.relay.conversations.ConversationEvents.ConversationChanged;
import cl.relay.conversations.ConversationEvents.MessagePosted;
import cl.relay.conversations.internal.ConversationStore;
import cl.relay.members.Membership;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import cl.relay.members.TeamScope;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The members' side, with the member's organization bound (panel request). Owners and admins see every conversation;
 * an agent sees the waiting (and AI-attended) ones of their areas (and sites) plus the ones assigned to them.
 */
@Service
public class Inbox {

    public static final int MAX_MESSAGE_LENGTH = WidgetConversations.MAX_MESSAGE_LENGTH;
    private static final int LIST_LIMIT = 200;

    private final JdbcClient jdbc;
    private final ConversationStore store;
    private final ApplicationEventPublisher events;

    Inbox(JdbcClient jdbc, ConversationStore store, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.store = store;
        this.events = events;
    }

    /** Open conversations (waiting or assigned) the member can see, most recent activity first. */
    @Transactional(readOnly = true)
    public List<ConversationView> open(Membership member, TeamScope scope) {
        Visibility visibility = visibility(member, scope);
        return store.views(
                member.organizationId(),
                "c.status <> 'CLOSED' AND " + visibility.condition(),
                visibility.params(),
                LIST_LIMIT);
    }

    @Transactional(readOnly = true)
    public ConversationView get(Membership member, TeamScope scope, UUID conversationId) {
        requireVisible(member, scope, conversationId);
        return store.view(member.organizationId(), conversationId).orElseThrow(ConversationNotFoundException::new);
    }

    @Transactional(readOnly = true)
    public List<MessageView> messages(Membership member, TeamScope scope, UUID conversationId, @Nullable UUID after) {
        requireVisible(member, scope, conversationId);
        return store.messages(member.organizationId(), conversationId, after);
    }

    /**
     * A member's reply. Replying to a waiting or AI-attended conversation takes it (it leaves the others' queue, and
     * the assistant stops); an assigned one only takes replies from its assignee, or from an owner or admin.
     */
    @Transactional
    public MessageView reply(Membership member, TeamScope scope, UUID conversationId, String text) {
        String body = text == null ? "" : text.strip();
        if (body.isEmpty() || body.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("Message must have 1 to " + MAX_MESSAGE_LENGTH + " characters");
        }
        // Lock the row first: what is read below then includes any change a colleague committed meanwhile
        lockConversation(member.organizationId(), conversationId);
        ConversationView conversation = get(member, scope, conversationId);
        ConversationStatus status = conversation.status();
        if (status == ConversationStatus.WAITING
                || status == ConversationStatus.AI
                || status == ConversationStatus.CLOSED) {
            if (!assign(member.organizationId(), conversationId, member.memberId(), status)) {
                // Someone else took it between reading and writing; owners and admins may still answer
                ConversationView now = get(member, scope, conversationId);
                if (member.role() == Role.AGENT && !member.memberId().equals(now.assignedMemberId())) {
                    throw new ConversationNotFoundException();
                }
            } else if (status == ConversationStatus.AI) {
                // Taking it from the assistant leaves a note, as taking from the queue does: it marks where the AI's
                // replies in this conversation end
                takenFromAi(member, conversationId);
            }
        } else if (!member.memberId().equals(conversation.assignedMemberId()) && member.role() == Role.AGENT) {
            throw new ConversationNotFoundException();
        }
        MessageView message = store.insertMessage(
                member.organizationId(), conversationId, SenderType.MEMBER, member.memberId(), body);
        // Members who write have read everything before
        store.markRead(member.organizationId(), conversationId, message.id(), false);
        events.publishEvent(new MessagePosted(
                member.organizationId(),
                store.view(member.organizationId(), conversationId).orElseThrow(),
                message));
        return message;
    }

    @Transactional
    public void markRead(Membership member, TeamScope scope, UUID conversationId, UUID messageId) {
        requireVisible(member, scope, conversationId);
        store.markRead(member.organizationId(), conversationId, messageId, false);
        events.publishEvent(new ConversationChanged(
                member.organizationId(),
                store.view(member.organizationId(), conversationId).orElseThrow()));
    }

    /** Whether the member may follow this conversation (STOMP subscription). */
    @Transactional(readOnly = true)
    public boolean canView(Membership member, TeamScope scope, UUID conversationId) {
        Visibility visibility = visibility(member, scope);
        Map<String, Object> params = new HashMap<>(visibility.params());
        params.put("organizationId", member.organizationId());
        params.put("conversationId", conversationId);
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM conversation c WHERE c.organization_id = :organizationId"
                        + " AND c.id = :conversationId AND " + visibility.condition() + ")")
                .params(params)
                .query(Boolean.class)
                .single();
    }

    /** A member who may receive news of a conversation, and whether they may see it now. */
    public record Recipient(UUID memberId, boolean canView) {}

    /**
     * Who hears about a change to this conversation: every active owner and admin, its assignee, and the agents whose
     * access covers its area on its site. Those who may no longer see it (taken by a colleague, closed) only learn
     * that it left their list. Runs with the organization bound.
     */
    @Transactional(readOnly = true)
    public List<Recipient> recipients(UUID organizationId, ConversationView conversation) {
        return jdbc.sql("""
                        SELECT m.id, (m.role <> 'AGENT' OR m.id IS NOT DISTINCT FROM CAST(:assignee AS uuid)
                                      OR (CAST(:status AS text) IN ('WAITING', 'AI') AND covers.yes)) AS can_view
                        FROM member m
                        CROSS JOIN LATERAL (SELECT EXISTS (
                                SELECT 1 FROM team_access a
                                WHERE a.organization_id = m.organization_id AND a.member_id = m.id
                                  AND a.team_id = :teamId AND (a.site_id IS NULL OR a.site_id = :siteId)) AS yes) covers
                        WHERE m.organization_id = :organizationId AND m.status = 'ACTIVE'
                          AND (m.role <> 'AGENT' OR m.id IS NOT DISTINCT FROM CAST(:assignee AS uuid) OR covers.yes)
                        """)
                .param("organizationId", organizationId)
                .param("assignee", conversation.assignedMemberId())
                .param("status", conversation.status().name())
                .param("teamId", conversation.teamId())
                .param("siteId", conversation.siteId())
                .query((rs, row) -> new Recipient(rs.getObject("id", UUID.class), rs.getBoolean("can_view")))
                .list();
    }

    /**
     * Active members who may take a conversation of this area on this site: owners, admins and the agents who cover it.
     * Runs with the organization bound.
     */
    public List<UUID> queueMembers(UUID organizationId, UUID teamId, UUID siteId) {
        return jdbc.sql("""
                        SELECT m.id FROM member m
                        WHERE m.organization_id = :organizationId AND m.status = 'ACTIVE'
                          AND (m.role <> 'AGENT' OR EXISTS (
                                SELECT 1 FROM team_access a
                                WHERE a.organization_id = m.organization_id AND a.member_id = m.id
                                  AND a.team_id = :teamId AND (a.site_id IS NULL OR a.site_id = :siteId)))
                        """)
                .param("organizationId", organizationId)
                .param("teamId", teamId)
                .param("siteId", siteId)
                .query(UUID.class)
                .list();
    }

    /** The system note of a member taking the conversation from the assistant; announced after commit. */
    private void takenFromAi(Membership member, UUID conversationId) {
        String name = jdbc.sql("""
                        SELECT u.name FROM member m JOIN app_user u ON u.id = m.user_id
                        WHERE m.organization_id = ? AND m.id = ?
                        """)
                .params(member.organizationId(), member.memberId())
                .query(String.class)
                .single();
        MessageView note = store.insertMessage(
                member.organizationId(), conversationId, SenderType.SYSTEM, null, name + " tomó la conversación.");
        events.publishEvent(new MessagePosted(
                member.organizationId(),
                store.view(member.organizationId(), conversationId).orElseThrow(),
                note));
    }

    private void lockConversation(UUID organizationId, UUID conversationId) {
        jdbc.sql("SELECT id FROM conversation WHERE organization_id = ? AND id = ? FOR UPDATE")
                .params(organizationId, conversationId)
                .query(UUID.class)
                .optional();
    }

    /** Assigns it only if it still has the status that was read, so two members replying at once cannot both win. */
    private boolean assign(UUID organizationId, UUID conversationId, UUID memberId, ConversationStatus expected) {
        return jdbc.sql("""
                        UPDATE conversation SET status = 'ASSIGNED', assigned_member_id = ?, closed_at = NULL
                        WHERE organization_id = ? AND id = ? AND status = ?
                        """)
                        .params(memberId, organizationId, conversationId, expected.name())
                        .update()
                == 1;
    }

    private void requireVisible(Membership member, TeamScope scope, UUID conversationId) {
        if (!canView(member, scope, conversationId)) {
            throw new ConversationNotFoundException();
        }
    }

    /** SQL condition over alias {@code c}, with its parameters. */
    record Visibility(String condition, Map<String, Object> params) {}

    static Visibility visibility(Membership member, TeamScope scope) {
        if (member.role() != Role.AGENT || scope.allTeams()) {
            return new Visibility("true", Map.of());
        }
        Map<String, Object> params = new HashMap<>();
        params.put("me", member.memberId());
        StringBuilder areas = new StringBuilder("false");
        List<TeamAccessEntry> entries = scope.entries();
        for (int i = 0; i < entries.size(); i++) {
            TeamAccessEntry entry = entries.get(i);
            params.put("t" + i, entry.teamId());
            areas.append(" OR (c.team_id = :t").append(i);
            if (entry.siteId() != null) {
                params.put("s" + i, entry.siteId());
                areas.append(" AND c.site_id = :s").append(i);
            }
            areas.append(")");
        }
        return new Visibility(
                "(c.assigned_member_id = :me OR (c.status IN ('WAITING', 'AI') AND (" + areas + ")))", params);
    }
}
