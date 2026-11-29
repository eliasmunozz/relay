package cl.relay.conversations;

import cl.relay.conversations.ConversationEvents.MessagePosted;
import cl.relay.conversations.internal.ConversationStore;
import cl.relay.members.Membership;
import cl.relay.members.Role;
import cl.relay.members.TeamScope;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The queue: take, release, reassign and close. Each change is one conditional UPDATE, so two members acting at the
 * same time cannot both win, and each leaves a system message in the history (members only).
 */
@Service
public class ConversationActions {

    /** Someone who may be given a conversation. */
    public record Assignee(UUID memberId, String name, Role role) {}

    private final JdbcClient jdbc;
    private final ConversationStore store;
    private final Inbox inbox;
    private final ApplicationEventPublisher events;

    ConversationActions(JdbcClient jdbc, ConversationStore store, Inbox inbox, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.store = store;
        this.inbox = inbox;
        this.events = events;
    }

    /**
     * Takes a waiting conversation, or one the assistant attends (the assistant stops). Throws
     * {@link ConversationTakenException} when someone else was first.
     */
    @Transactional
    public ConversationView take(Membership member, TeamScope scope, UUID conversationId) {
        ConversationView conversation = inAreaOf(member, scope, conversationId);
        if (member.memberId().equals(conversation.assignedMemberId())
                && conversation.status() == ConversationStatus.ASSIGNED) {
            return conversation;
        }
        int updated = jdbc.sql("""
                        UPDATE conversation SET status = 'ASSIGNED', assigned_member_id = ?, closed_at = NULL
                        WHERE organization_id = ? AND id = ? AND status IN ('WAITING', 'AI')
                        """)
                .params(member.memberId(), member.organizationId(), conversationId)
                .update();
        if (updated == 0) {
            throw new ConversationTakenException();
        }
        return changed(member, conversationId, memberName(member) + " tomó la conversación.");
    }

    /** Back to the area's queue: by its assignee, or by an owner or admin. */
    @Transactional
    public ConversationView release(Membership member, TeamScope scope, UUID conversationId) {
        ConversationView conversation = requireAssigned(member, scope, conversationId);
        int updated = jdbc.sql("""
                        UPDATE conversation SET status = 'WAITING', assigned_member_id = NULL
                        WHERE organization_id = ? AND id = ? AND status = 'ASSIGNED' AND assigned_member_id = ?
                        """)
                .params(member.organizationId(), conversationId, conversation.assignedMemberId())
                .update();
        if (updated == 0) {
            throw new ConversationTakenException();
        }
        return changed(member, conversationId, memberName(member) + " devolvió la conversación a la cola.");
    }

    /**
     * Gives the conversation to another active member who covers its area on its site. Owners and admins may reassign
     * any open conversation; an agent only the ones assigned to them.
     */
    @Transactional
    public ConversationView reassign(Membership member, TeamScope scope, UUID conversationId, UUID toMemberId) {
        ConversationView conversation = inbox.get(member, scope, conversationId);
        boolean manager = member.role() != Role.AGENT;
        if (conversation.status() == ConversationStatus.CLOSED
                || (!manager && !member.memberId().equals(conversation.assignedMemberId()))) {
            throw new ConversationNotFoundException();
        }
        Assignee target = assignees(member, scope, conversationId).stream()
                .filter(a -> a.memberId().equals(toMemberId))
                .findFirst()
                .orElseThrow(InvalidAssigneeException::new);
        int updated = jdbc.sql("""
                        UPDATE conversation SET status = 'ASSIGNED', assigned_member_id = ?
                        WHERE organization_id = ? AND id = ? AND status <> 'CLOSED'
                          AND assigned_member_id IS NOT DISTINCT FROM ?
                        """)
                .params(toMemberId, member.organizationId(), conversationId, conversation.assignedMemberId())
                .update();
        if (updated == 0) {
            throw new ConversationTakenException();
        }
        return changed(member, conversationId, memberName(member) + " asignó la conversación a " + target.name() + ".");
    }

    /** Closes it: by its assignee, or by an owner or admin. The visitor writing again reopens it in the queue. */
    @Transactional
    public ConversationView close(Membership member, TeamScope scope, UUID conversationId) {
        ConversationView conversation = inbox.get(member, scope, conversationId);
        boolean manager = member.role() != Role.AGENT;
        if (conversation.status() == ConversationStatus.CLOSED) {
            return conversation;
        }
        if (!manager && !member.memberId().equals(conversation.assignedMemberId())) {
            throw new ConversationNotFoundException();
        }
        // An agent closes only what is still theirs: a colleague may have reassigned it since it was read
        int updated = jdbc.sql("""
                        UPDATE conversation SET status = 'CLOSED', closed_at = now()
                        WHERE organization_id = ? AND id = ? AND status <> 'CLOSED'
                          AND (CAST(? AS boolean) OR assigned_member_id = ?)
                        """)
                .params(member.organizationId(), conversationId, manager, member.memberId())
                .update();
        if (updated == 0) {
            // Closed meanwhile (nothing more to say), or no longer this member's (the read below says which)
            ConversationView now = inbox.get(member, scope, conversationId);
            if (now.status() == ConversationStatus.CLOSED) {
                return now;
            }
            throw new ConversationTakenException();
        }
        return changed(member, conversationId, "Conversación cerrada por " + memberName(member) + ".");
    }

    /**
     * Active members who may hold this conversation: owners and admins, and agents whose access covers its area on its
     * site. The current assignee is left out.
     */
    @Transactional(readOnly = true)
    public List<Assignee> assignees(Membership member, TeamScope scope, UUID conversationId) {
        ConversationView conversation = inbox.get(member, scope, conversationId);
        return jdbc.sql("""
                        SELECT m.id, u.name, m.role FROM member m JOIN app_user u ON u.id = m.user_id
                        WHERE m.organization_id = :organizationId AND m.status = 'ACTIVE'
                          AND (m.role <> 'AGENT' OR EXISTS (
                                SELECT 1 FROM team_access a
                                WHERE a.organization_id = m.organization_id AND a.member_id = m.id
                                  AND a.team_id = :teamId AND (a.site_id IS NULL OR a.site_id = :siteId)))
                          AND m.id IS DISTINCT FROM CAST(:assignee AS uuid)
                        ORDER BY u.name
                        """)
                .param("organizationId", member.organizationId())
                .param("teamId", conversation.teamId())
                .param("siteId", conversation.siteId())
                .param("assignee", conversation.assignedMemberId())
                .query((rs, row) -> new Assignee(
                        rs.getObject("id", UUID.class), rs.getString("name"), Role.valueOf(rs.getString("role"))))
                .list();
    }

    /**
     * The conversation as a member may act on it to take it. A waiting one of their areas, or one of theirs, is seen as
     * it is: a colleague who took it first gets 409, as the panel expects, not 404. Closed ones stay hidden from agents.
     */
    private ConversationView inAreaOf(Membership member, TeamScope scope, UUID conversationId) {
        ConversationView conversation =
                store.view(member.organizationId(), conversationId).orElseThrow(ConversationNotFoundException::new);
        if (member.memberId().equals(conversation.assignedMemberId())) {
            return conversation;
        }
        boolean agentOutOfReach = member.role() == Role.AGENT
                && (!scope.includes(conversation.teamId(), conversation.siteId())
                        || conversation.status() == ConversationStatus.CLOSED);
        if (agentOutOfReach) {
            throw new ConversationNotFoundException();
        }
        return conversation;
    }

    private ConversationView requireAssigned(Membership member, TeamScope scope, UUID conversationId) {
        ConversationView conversation = inbox.get(member, scope, conversationId);
        boolean mine = member.memberId().equals(conversation.assignedMemberId());
        if (conversation.status() != ConversationStatus.ASSIGNED || (!mine && member.role() == Role.AGENT)) {
            throw new ConversationNotFoundException();
        }
        return conversation;
    }

    /** Leaves the system message and announces the new state (after commit). */
    private ConversationView changed(Membership member, UUID conversationId, String note) {
        MessageView message =
                store.insertMessage(member.organizationId(), conversationId, SenderType.SYSTEM, null, note);
        ConversationView view =
                store.view(member.organizationId(), conversationId).orElseThrow();
        events.publishEvent(new MessagePosted(member.organizationId(), view, message));
        return view;
    }

    private String memberName(Membership member) {
        return jdbc.sql(
                        "SELECT u.name FROM member m JOIN app_user u ON u.id = m.user_id WHERE m.organization_id = ? AND m.id = ?")
                .params(member.organizationId(), member.memberId())
                .query(String.class)
                .single();
    }
}
