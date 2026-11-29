package cl.relay.members;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.organizations.OrganizationService;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** RLS on the phase 1 tables, through the app's own connection role (no BYPASSRLS). */
@SpringBootTest
class MembersRowLevelSecurityTest {

    @Autowired
    OrganizationService organizations;

    @Autowired
    MemberAdministration administration;

    @Autowired
    UserAccounts users;

    @Autowired
    JdbcClient jdbc;

    TestTeams teams;

    @BeforeEach
    void setUp() {
        teams = new TestTeams(organizations, administration, users);
    }

    @Test
    void organizationSeesOnlyItsOwnMembers() {
        UUID first = teams.organization();
        UUID second = teams.organization();
        MemberView inFirst = teams.member(first, Role.OWNER);
        MemberView inSecond = teams.member(second, Role.OWNER);

        List<UUID> visible = TenantContext.callAs(first, () -> memberIds());

        assertThat(visible).contains(inFirst.id()).doesNotContain(inSecond.id());
        assertThat(memberIds()).as("nothing bound").isEmpty();
    }

    @Test
    void aUserSeesTheirOwnMembershipsInEveryOrganizationAndNobodyElses() {
        UUID first = teams.organization();
        UUID second = teams.organization();
        MemberView owner = teams.member(first, Role.OWNER);
        MemberView sameUserElsewhere = teams.addMember(second, owner.email(), Role.AGENT);
        MemberView colleague = teams.member(first, Role.AGENT);

        List<UUID> visible = TenantContext.callAsUser(owner.userId(), () -> memberIds());

        assertThat(visible)
                .containsExactlyInAnyOrder(owner.id(), sameUserElsewhere.id())
                .doesNotContain(colleague.id());
    }

    @Test
    void readingOwnMembershipsDoesNotAllowChangingThem() {
        UUID first = teams.organization();
        MemberView agent = teams.member(first, Role.AGENT);

        int updated = TenantContext.callAsUser(
                agent.userId(),
                () -> jdbc.sql("UPDATE member SET role = 'ADMIN' WHERE id = ?")
                        .param(agent.id())
                        .update());
        int deleted = TenantContext.callAsUser(
                agent.userId(),
                () -> jdbc.sql("DELETE FROM member WHERE id = ?")
                        .param(agent.id())
                        .update());

        assertThat(updated).isZero();
        assertThat(deleted).isZero();
    }

    @Test
    void accessCannotPointAtAnotherOrganizationsArea() {
        UUID first = teams.organization();
        UUID second = teams.organization();
        MemberView agent = teams.member(first, Role.AGENT);
        UUID otherTeam = TenantContext.callAs(second, () -> insertTeam(second));

        // Plain foreign keys ignore RLS: the composite key (organization_id, team_id) is what stops this
        assertThatThrownBy(() -> TenantContext.callAs(
                        first,
                        () -> jdbc.sql("INSERT INTO team_access (organization_id, member_id, team_id) VALUES (?, ?, ?)")
                                .params(first, agent.id(), otherTeam)
                                .update()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rowsCannotBeWrittenForAnotherOrganization() {
        UUID first = teams.organization();
        UUID second = teams.organization();
        MemberView agent = teams.member(first, Role.AGENT);

        assertThatThrownBy(() -> TenantContext.callAs(
                        first,
                        () -> jdbc.sql("INSERT INTO member (organization_id, user_id, role) VALUES (?, ?, 'ADMIN')")
                                .params(second, agent.userId())
                                .update()))
                .rootCause()
                .hasMessageContaining("row-level security");
    }

    @Test
    void invitationLinkFindsItsOrganizationBeforeAnyIsBound() {
        UUID organization = teams.organization();
        TenantContext.callAs(
                organization,
                () -> jdbc.sql(
                                "INSERT INTO invitation (organization_id, email, role, token_hash, expires_at)"
                                        + " VALUES (?, 'nueva@relay.test', 'AGENT', 'hash-de-prueba-' || ?, now() + interval '1 day')")
                        .params(organization, organization)
                        .update());

        UUID found = jdbc.sql("SELECT invitation_organization(?)")
                .param("hash-de-prueba-" + organization)
                .query(UUID.class)
                .single();
        Integer visibleRows =
                jdbc.sql("SELECT count(*) FROM invitation").query(Integer.class).single();

        assertThat(found).isEqualTo(organization);
        assertThat(visibleRows).as("the table itself stays hidden").isZero();
    }

    private List<UUID> memberIds() {
        return jdbc.sql("SELECT id FROM member").query(UUID.class).list();
    }

    private UUID insertTeam(UUID organizationId) {
        UUID company = jdbc.sql("SELECT id FROM company WHERE organization_id = ?")
                .param(organizationId)
                .query(UUID.class)
                .single();
        return jdbc.sql("INSERT INTO team (organization_id, company_id, name) VALUES (?, ?, 'SAC') RETURNING id")
                .params(organizationId, company)
                .query(UUID.class)
                .single();
    }
}
