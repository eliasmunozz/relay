package cl.relay.members;

import cl.relay.members.internal.Member;
import cl.relay.members.internal.MemberRepository;
import cl.relay.members.internal.TeamAccess;
import cl.relay.members.internal.TeamAccessRepository;
import cl.relay.users.UserAccount;
import cl.relay.users.UserAccounts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Team management of an organization, for its owner and admins (panel) or a platform admin. Runs with the actor's
 * organization bound; every query also names it, since RLS alone would let a user read their own rows elsewhere.
 */
@Service
public class MemberAdministration {

    private static final String MEMBER_VIEWS = """
            SELECT m.id, m.user_id, u.name, u.email, m.role, m.status, m.created_at
            FROM member m JOIN app_user u ON u.id = m.user_id
            WHERE m.organization_id = :organizationId
            """;

    private final MemberRepository members;
    private final TeamAccessRepository teamAccess;
    private final UserAccounts users;
    private final JdbcClient jdbc;

    MemberAdministration(
            MemberRepository members, TeamAccessRepository teamAccess, UserAccounts users, JdbcClient jdbc) {
        this.members = members;
        this.teamAccess = teamAccess;
        this.users = users;
        this.jdbc = jdbc;
    }

    /** Owner first, then admins and agents, each by name. */
    @Transactional(readOnly = true)
    public List<MemberView> list(Actor actor) {
        Map<UUID, List<TeamAccessEntry>> access = teamAccessByMember(actor.organizationId());
        return jdbc.sql(
                        MEMBER_VIEWS
                                + " ORDER BY CASE m.role WHEN 'OWNER' THEN 0 WHEN 'ADMIN' THEN 1 ELSE 2 END, lower(u.name), m.id")
                .param("organizationId", actor.organizationId())
                .query((rs, row) -> view(rs, access))
                .list();
    }

    /**
     * Creates the account with a temporary password, or adds the existing account of that email (its name and
     * password stay as they are).
     */
    @Transactional
    public MemberCreated create(Actor actor, NewMember request) {
        requireAssignable(actor, request.role());
        Optional<UserAccount> existing = users.findByEmail(request.email());
        UserAccount user =
                existing.orElseGet(() -> users.create(request.name(), request.email(), request.password(), true));
        if (members.findByOrganizationIdAndUserId(actor.organizationId(), user.id())
                .isPresent()) {
            throw new AlreadyMemberException();
        }
        Member member = members.saveAndFlush(new Member(actor.organizationId(), user.id(), request.role()));
        return new MemberCreated(view(actor.organizationId(), member.id()), existing.isPresent());
    }

    @Transactional
    public MemberView changeRole(Actor actor, UUID memberId, Role role) {
        Member member = find(actor, memberId);
        if (!MemberRules.canChangeRole(actor, member.id(), member.role(), role)) {
            throw new MemberActionForbiddenException("Cannot change this member's role");
        }
        member.changeRole(role);
        if (role != Role.AGENT) {
            // Admins see every area: access entries only mean something for agents
            teamAccess.deleteByMember(actor.organizationId(), member.id());
        }
        members.flush();
        return view(actor.organizationId(), member.id());
    }

    @Transactional
    public MemberView changeStatus(Actor actor, UUID memberId, MemberStatus status) {
        Member member = find(actor, memberId);
        if (!MemberRules.canManage(actor, member.id(), member.role())) {
            throw new MemberActionForbiddenException("Cannot manage this member");
        }
        // A disabled member loses access on their next request: the panel reads the membership on every request
        member.changeStatus(status);
        members.flush();
        return view(actor.organizationId(), member.id());
    }

    /**
     * A temporary password that closes the member's sessions. An organization's own admins may only do it for people
     * who belong to that organization alone; for anyone else it would hand over their other organizations too.
     */
    @Transactional
    public void setTemporaryPassword(Actor actor, UUID memberId, String password) {
        Member member = find(actor, memberId);
        if (!MemberRules.canSetPassword(actor, member.id(), member.role())) {
            throw new MemberActionForbiddenException("Cannot set this member's password");
        }
        if (!actor.isPlatform() && hasOtherMemberships(member)) {
            throw new OtherOrganizationsException();
        }
        users.setTemporaryPassword(member.userId(), password);
    }

    /** Replaces an agent's access by area. */
    @Transactional
    public MemberView replaceTeamAccess(Actor actor, UUID memberId, List<TeamAccessEntry> entries) {
        Member member = find(actor, memberId);
        if (!MemberRules.canManage(actor, member.id(), member.role()) || member.role() != Role.AGENT) {
            throw new MemberActionForbiddenException("Access by area is only for agents the actor manages");
        }
        LinkedHashSet<TeamAccessEntry> distinct = new LinkedHashSet<>(entries);
        distinct.forEach(entry -> requireValidEntry(actor.organizationId(), entry));
        teamAccess.deleteByMember(actor.organizationId(), member.id());
        distinct.forEach(entry ->
                teamAccess.save(new TeamAccess(actor.organizationId(), member.id(), entry.teamId(), entry.siteId())));
        teamAccess.flush();
        return view(actor.organizationId(), member.id());
    }

    boolean ownerExists(UUID organizationId) {
        return members.existsByOrganizationIdAndRole(organizationId, Role.OWNER);
    }

    void requireAssignable(Actor actor, Role role) {
        if (!MemberRules.assignableRoles(actor, ownerExists(actor.organizationId()))
                .contains(role)) {
            throw new MemberActionForbiddenException("Cannot give the role " + role);
        }
    }

    private Member find(Actor actor, UUID memberId) {
        return members.findByOrganizationIdAndId(actor.organizationId(), memberId)
                .orElseThrow(MemberNotFoundException::new);
    }

    private boolean hasOtherMemberships(Member member) {
        return jdbc.sql("SELECT user_has_other_memberships(?, ?)")
                .params(member.userId(), member.organizationId())
                .query(Boolean.class)
                .single();
    }

    /** The area, and the site if given, exist in the organization (RLS hides others) and belong to one company. */
    private void requireValidEntry(UUID organizationId, TeamAccessEntry entry) {
        Optional<UUID> teamCompany = companyOf("team", organizationId, entry.teamId());
        if (teamCompany.isEmpty()) {
            throw new InvalidTeamAccessException();
        }
        if (entry.siteId() != null && !teamCompany.equals(companyOf("site", organizationId, entry.siteId()))) {
            throw new InvalidTeamAccessException();
        }
    }

    private Optional<UUID> companyOf(String table, UUID organizationId, UUID id) {
        // table is one of two constants above, never input
        return jdbc.sql("SELECT company_id FROM " + table + " WHERE organization_id = ? AND id = ?")
                .params(organizationId, id)
                .query(UUID.class)
                .optional();
    }

    private MemberView view(UUID organizationId, UUID memberId) {
        Map<UUID, List<TeamAccessEntry>> access = teamAccessByMember(organizationId);
        return jdbc.sql(MEMBER_VIEWS + " AND m.id = :memberId")
                .param("organizationId", organizationId)
                .param("memberId", memberId)
                .query((rs, row) -> view(rs, access))
                .single();
    }

    private Map<UUID, List<TeamAccessEntry>> teamAccessByMember(UUID organizationId) {
        return jdbc
                .sql("SELECT member_id, team_id, site_id FROM team_access WHERE organization_id = ? ORDER BY id")
                .param(organizationId)
                .query((rs, row) -> Map.entry(
                        rs.getObject("member_id", UUID.class),
                        new TeamAccessEntry(rs.getObject("team_id", UUID.class), rs.getObject("site_id", UUID.class))))
                .list()
                .stream()
                .collect(Collectors.groupingBy(
                        Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    private static MemberView view(ResultSet rs, Map<UUID, List<TeamAccessEntry>> access) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        return new MemberView(
                id,
                rs.getObject("user_id", UUID.class),
                rs.getString("name"),
                rs.getString("email"),
                Role.valueOf(rs.getString("role")),
                MemberStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("created_at").toInstant(),
                access.getOrDefault(id, List.of()));
    }
}
