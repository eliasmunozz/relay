package cl.relay.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.ai.AiService;
import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.organizations.OrganizationService;
import cl.relay.schedule.OpeningHours;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.ConversationRows;
import cl.relay.support.ConversationRows.Scene;
import cl.relay.support.FakeAiClient;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Settings of the assistant (defaults, validation, saving) and the rule that says when it attends. */
@SpringBootTest
class AssistantsTest {

    private static final String SANTIAGO = "America/Santiago";

    @Autowired
    Assistants assistants;

    @Autowired
    SiteAssistantGate gate;

    @Autowired
    AiService ai;

    @Autowired
    FakeAiClient client;

    @Autowired
    OpeningHours hours;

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
    ConversationRows rows;
    Scene scene;
    Actor owner;
    UUID company;

    @BeforeEach
    void setUp() {
        client.reset();
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
        rows = new ConversationRows(fixtures, jdbc);
        scene = rows.scene();
        owner = ConversationFixtures.actorOf(scene.organization(), scene.owner());
        company = fixtures.company(scene.organization());
    }

    @Test
    void aSiteWithoutSettingsHasTheDefaults() {
        AssistantSettings settings = assistants.settings(scene.organization(), scene.site());

        assertThat(settings.siteId()).isEqualTo(scene.site());
        assertThat(settings.enabled()).isFalse();
        assertThat(settings.name()).isEqualTo("relAI");
        assertThat(settings.instructions()).isEmpty();
        assertThat(settings.knowledge()).isEmpty();
        assertThat(settings.teamIds()).isEmpty();
        assertThat(settings.mode()).isEqualTo(AssistantMode.NO_AGENTS);
        assertThat(settings.maxReplies()).isEqualTo(8);
    }

    @Test
    void anUnknownSiteIsNotFound() {
        UUID organization = scene.organization();
        assertThatThrownBy(() -> assistants.settings(organization, UUID.randomUUID()))
                .isInstanceOf(AssistantSiteNotFoundException.class);
    }

    @Test
    void savingReplacesTheSettingsOfTheSite() {
        UUID organization = scene.organization();
        AssistantSettings saved = assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(
                        true,
                        " Sofía ",
                        " Atiendes envíos. ",
                        "Envíos en 3 días.",
                        List.of(scene.team()),
                        "OUTSIDE_HOURS",
                        5));

        assertThat(saved)
                .isEqualTo(new AssistantSettings(
                        scene.site(),
                        true,
                        "Sofía",
                        "Atiendes envíos.",
                        "Envíos en 3 días.",
                        List.of(scene.team()),
                        AssistantMode.OUTSIDE_HOURS,
                        5));
        assertThat(assistants.settings(organization, scene.site())).isEqualTo(saved);

        AssistantSettings again = assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(false, "Sofía", "Atiendes envíos.", "", List.of(), "ALWAYS", 2));
        assertThat(again.enabled()).isFalse();
        assertThat(again.teamIds()).isEmpty();
        assertThat(again.mode()).isEqualTo(AssistantMode.ALWAYS);
        assertThat(again.maxReplies()).isEqualTo(2);
    }

    @Test
    void everyWrongFieldIsReportedAtOnce() {
        UUID organization = scene.organization();
        UUID otherOrganizationsTeam =
                new ConversationRows(fixtures, jdbc).scene().team();
        UUID otherAreaOfTheSameOrganization = fixtures.team(organization, owner, company, "Ventas sin canal");

        assertThatThrownBy(() -> assistants.update(
                        organization,
                        scene.site(),
                        new AssistantUpdate(
                                true,
                                "  ",
                                "x".repeat(4001),
                                "y".repeat(20001),
                                List.of(otherOrganizationsTeam, otherAreaOfTheSameOrganization),
                                "SOMETIMES",
                                31)))
                .isInstanceOfSatisfying(
                        InvalidAssistantException.class,
                        e -> assertThat(e.errors())
                                .containsOnlyKeys("name", "instructions", "knowledge", "teamIds", "mode", "maxReplies")
                                .containsEntry("name", "Escribe el nombre.")
                                .containsEntry("instructions", "Usa como máximo 4.000 caracteres.")
                                .containsEntry("knowledge", "Usa como máximo 20.000 caracteres.")
                                .containsEntry("teamIds", "Elige áreas de este sitio.")
                                .containsEntry("mode", "Elige cuándo atiende.")
                                .containsEntry("maxReplies", "Elige entre 1 y 30 respuestas."));
        assertThatThrownBy(() -> assistants.update(
                        organization,
                        scene.site(),
                        new AssistantUpdate(true, "Sofía", "   ", "", List.of(), "ALWAYS", 3)))
                .isInstanceOfSatisfying(
                        InvalidAssistantException.class,
                        e -> assertThat(e.errors())
                                .containsOnlyKeys("enabled")
                                .containsEntry("enabled", "Escribe las instrucciones antes de activarlo."));
        // Nothing was saved by the failed attempts
        assertThat(assistants.settings(organization, scene.site()).enabled()).isFalse();
    }

    @Test
    void theAssistantOfAnUnknownSiteCannotBeSaved() {
        UUID organization = scene.organization();
        assertThatThrownBy(() -> assistants.update(
                        organization,
                        UUID.randomUUID(),
                        new AssistantUpdate(false, "Sofía", "", "", List.of(), "ALWAYS", 3)))
                .isInstanceOf(AssistantSiteNotFoundException.class);
    }

    @Test
    void noSettingsOrDisabledOrWithoutInstructionsMeansNoAttending() {
        UUID organization = scene.organization();
        ai.configure(organization, true, 100_000);
        assertThat(attend(scene.team())).isNull();

        assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(false, "Sofía", "Atiendes envíos.", "", List.of(), "ALWAYS", 3));
        assertThat(attend(scene.team())).isNull();

        assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(true, "Sofía", "Atiendes envíos.", "", List.of(), "ALWAYS", 3));
        assertThat(attend(scene.team())).isEqualTo("Sofía");

        fixtures.write(organization, "UPDATE ai_assistant SET instructions = '' WHERE site_id = ?", scene.site());
        assertThat(attend(scene.team())).isNull();
    }

    @Test
    void itDoesNotAttendWhileAiCannotBeUsed() {
        UUID organization = scene.organization();
        assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(true, "Sofía", "Atiendes envíos.", "", List.of(), "ALWAYS", 3));
        assertThat(attend(scene.team())).isNull(); // AI is off for the organization by default

        ai.configure(organization, true, 100_000);
        assertThat(attend(scene.team())).isEqualTo("Sofía");

        ai.configure(organization, true, 0);
        assertThat(attend(scene.team())).isNull(); // monthly limit spent
    }

    @Test
    void anAreaOutsideTheListDoesNotGetTheAssistant() {
        UUID organization = scene.organization();
        ai.configure(organization, true, 100_000);
        assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(true, "Sofía", "Atiendes envíos.", "", List.of(scene.team()), "ALWAYS", 3));

        assertThat(attend(scene.team())).isEqualTo("Sofía");
        assertThat(attend(UUID.randomUUID())).isNull();
    }

    @Test
    void alwaysAttendsEveryConversation() {
        UUID organization = scene.organization();
        ai.configure(organization, true, 100_000);
        assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(true, "Sofía", "Atiendes envíos.", "", List.of(), "ALWAYS", 3));

        assertThat(attend(scene.team())).isEqualTo("Sofía");
    }

    @Test
    void outsideHoursAttendsOnlyWhenTheAreaIsClosed() {
        UUID organization = scene.organization();
        ai.configure(organization, true, 100_000);
        assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(true, "Sofía", "Atiendes envíos.", "", List.of(), "OUTSIDE_HOURS", 3));

        // An area without hours is always in hours
        assertThat(attend(scene.team())).isNull();

        // A holiday of the company closes it for the whole day
        LocalDate today = LocalDate.now(ZoneId.of(SANTIAGO));
        TenantContext.runAs(organization, () -> hours.addHoliday(owner, company, today, "Feriado de prueba"));
        assertThat(attend(scene.team())).isEqualTo("Sofía");
    }

    @Test
    void noAgentsAttendsWhenNobodyConnectedMayTakeTheArea() {
        UUID organization = scene.organization();
        ai.configure(organization, true, 100_000);
        assistants.update(
                organization,
                scene.site(),
                new AssistantUpdate(true, "Sofía", "Atiendes envíos.", "", List.of(), "NO_AGENTS", 3));

        // In hours, and nobody has the panel open in these tests
        assertThat(attend(scene.team())).isEqualTo("Sofía");
    }

    private String attend(UUID team) {
        UUID organization = scene.organization();
        return TenantContext.callAs(organization, () -> gate.attending(organization, scene.site(), team));
    }
}
