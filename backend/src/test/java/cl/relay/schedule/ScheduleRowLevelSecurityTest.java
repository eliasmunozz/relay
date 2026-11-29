package cl.relay.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.users.UserAccounts;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Row level security of the phase 6 tables (team_hours and holiday), through the app's own connection role (no
 * BYPASSRLS), and the keys that tie them to their own organization.
 */
@SpringBootTest
class ScheduleRowLevelSecurityTest {

    @Autowired
    OrganizationService organizations;

    @Autowired
    MemberAdministration administration;

    @Autowired
    UserAccounts users;

    @Autowired
    StructureAdministration structure;

    @Autowired
    JdbcClient jdbc;

    ConversationFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
    }

    @Test
    void aTenantSeesOnlyItsOwnHoursAndHolidays() {
        Tenant first = tenant();
        Tenant second = tenant();

        assertThat(count(first.organization(), "team_hours", second.hours())).isZero();
        assertThat(count(first.organization(), "holiday", second.holiday())).isZero();
        assertThat(count(first.organization(), "team_hours", first.hours())).isEqualTo(1);
        assertThat(fixtures.read(first.organization(), "SELECT count(*) FROM team_hours", Long.class))
                .isEqualTo(1L);
        assertThat(fixtures.read(first.organization(), "SELECT count(*) FROM holiday", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void withoutATenantNothingIsVisible() {
        tenant();

        for (String table : List.of("team_hours", "holiday")) {
            assertThat(jdbc.sql("SELECT count(*) FROM " + table)
                            .query(Long.class)
                            .single())
                    .as(table)
                    .isZero();
        }
    }

    @Test
    void aTenantCannotWriteRowsOfAnotherTenant() {
        Tenant first = tenant();
        Tenant second = tenant();

        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO team_hours (organization_id, team_id, weekday, opens, closes)"
                                + " VALUES (?, ?, 2, '09:00', '13:00')",
                        second.organization(),
                        second.team()))
                .rootCause()
                .hasMessageContaining("row-level security");
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO holiday (organization_id, company_id, day, name) VALUES (?, ?, ?, 'Intrusa')",
                        second.organization(),
                        second.company(),
                        day(3)))
                .rootCause()
                .hasMessageContaining("row-level security");
    }

    @Test
    void aTenantCannotChangeOrDeleteRowsOfAnotherTenant() {
        Tenant first = tenant();
        Tenant second = tenant();

        int updated = fixtures.write(
                first.organization(), "UPDATE team_hours SET closes = '23:00' WHERE id = ?", second.hours());
        int deleted = fixtures.write(first.organization(), "DELETE FROM holiday WHERE id = ?", second.holiday());

        assertThat(updated).isZero();
        assertThat(deleted).isZero();
        assertThat(fixtures.read(
                        second.organization(),
                        "SELECT closes::text FROM team_hours WHERE id = ?",
                        String.class,
                        second.hours()))
                .isEqualTo("13:00:00");
        assertThat(count(second.organization(), "holiday", second.holiday())).isOne();
    }

    @Test
    void compositeKeysRejectReferencesAcrossTenantsEvenWhenRowSecurityAllowsTheRow() {
        Tenant first = tenant();
        Tenant second = tenant();

        // The rows belong to the bound organization, so RLS allows them; the keys name another organization's rows
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO team_hours (organization_id, team_id, weekday, opens, closes)"
                                + " VALUES (?, ?, 2, '09:00', '13:00')",
                        first.organization(),
                        second.team()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO holiday (organization_id, company_id, day, name) VALUES (?, ?, ?, 'Cruzado')",
                        first.organization(),
                        second.company(),
                        day(4)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private long count(UUID organization, String table, UUID id) {
        return fixtures.read(organization, "SELECT count(*) FROM " + table + " WHERE id = ?", Long.class, id);
    }

    private static LocalDate day(int plusDays) {
        return LocalDate.now().plusDays(plusDays);
    }

    /** A company with one area that has hours (Monday 09:00-13:00) and one holiday, as its own organization. */
    private Tenant tenant() {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID team = fixtures.team(organization, actor, company, "SAC");
        fixtures.write(
                organization,
                "INSERT INTO team_hours (organization_id, team_id, weekday, opens, closes)"
                        + " VALUES (?, ?, 1, '09:00', '13:00')",
                organization,
                team);
        fixtures.write(
                organization,
                "INSERT INTO holiday (organization_id, company_id, day, name) VALUES (?, ?, ?, 'Feriado')",
                organization,
                company,
                day(2));
        UUID hours = fixtures.read(organization, "SELECT id FROM team_hours WHERE team_id = ?", UUID.class, team);
        UUID holiday = fixtures.read(organization, "SELECT id FROM holiday WHERE company_id = ?", UUID.class, company);
        return new Tenant(organization, company, team, hours, holiday);
    }

    private record Tenant(UUID organization, UUID company, UUID team, UUID hours, UUID holiday) {}
}
