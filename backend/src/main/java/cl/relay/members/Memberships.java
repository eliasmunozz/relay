package cl.relay.members;

import cl.relay.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Memberships for the panel session: which organizations a user may enter, and the one a request acts as (read again
 * on every request, so a disabled member or a suspended organization is out at once). These methods bind the user or
 * the organization themselves, so they must run outside a transaction (its connection would be bound already).
 */
@Service
public class Memberships {

    private static final String ACTIVE_MEMBERSHIPS = """
            SELECT m.id, m.organization_id, o.name, m.role
            FROM member m JOIN organization o ON o.id = m.organization_id
            WHERE m.user_id = :userId AND m.status = 'ACTIVE' AND o.status = 'ACTIVE'
            """;

    private final JdbcClient jdbc;

    Memberships(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Active memberships in active organizations, by organization name. */
    public List<Membership> activeMembershipsOf(UUID userId) {
        requireNoTransaction();
        return TenantContext.callAsUser(
                userId,
                () -> jdbc.sql(ACTIVE_MEMBERSHIPS + " ORDER BY lower(o.name), o.id")
                        .param("userId", userId)
                        .query((rs, row) -> membership(rs))
                        .list());
    }

    public Optional<Membership> activeMembership(UUID userId, UUID organizationId) {
        requireNoTransaction();
        return TenantContext.callAs(
                organizationId,
                () -> jdbc.sql(ACTIVE_MEMBERSHIPS + " AND m.organization_id = :organizationId")
                        .param("userId", userId)
                        .param("organizationId", organizationId)
                        .query((rs, row) -> membership(rs))
                        .optional());
    }

    /** The areas a member works in; runs with the member's organization bound. */
    public TeamScope teamScope(Membership membership) {
        if (membership.role() != Role.AGENT) {
            return new TeamScope(true, List.of());
        }
        List<TeamAccessEntry> entries = jdbc.sql(
                        "SELECT team_id, site_id FROM team_access WHERE organization_id = ? AND member_id = ?")
                .params(membership.organizationId(), membership.memberId())
                .query((rs, row) ->
                        new TeamAccessEntry(rs.getObject("team_id", UUID.class), rs.getObject("site_id", UUID.class)))
                .list();
        return new TeamScope(false, entries);
    }

    private static Membership membership(ResultSet rs) throws SQLException {
        return new Membership(
                rs.getObject("organization_id", UUID.class),
                rs.getString("name"),
                rs.getObject("id", UUID.class),
                Role.valueOf(rs.getString("role")));
    }

    private static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Memberships binds its own connection: call it outside a transaction");
        }
    }
}
