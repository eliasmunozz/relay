package cl.relay.panel.internal;

import static cl.relay.support.ConversationFixtures.PANEL_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.schedule.Holiday;
import cl.relay.schedule.OpeningHours;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The hours page of the panel: the schedule of a company, the weekly ranges of an area, holidays and the time zone.
 * Owners and admins only; an agent gets 403 on every endpoint, and ids of another organization get 404.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PanelScheduleApiTest {

    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");
    private static final String COMPANIES = "/api/panel/companies/";
    private static final String TEAMS = "/api/panel/teams/";
    private static final String HOLIDAYS = "/api/panel/holidays/";
    private static final String NOT_FOUND = "No existe.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrganizationService organizations;

    @Autowired
    private MemberAdministration administration;

    @Autowired
    private UserAccounts users;

    @Autowired
    private StructureAdministration structure;

    @Autowired
    private OpeningHours hours;

    @Autowired
    private JdbcClient jdbc;

    private ConversationFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
    }

    // Schedule

    @Test
    void ownersAndAdminsReadTheScheduleOfTheirCompany() throws Exception {
        Scene scene = scene();

        getWith(scene.owner(), schedule(scene))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("America/Santiago"))
                .andExpect(jsonPath("$.holidays").isEmpty())
                .andExpect(jsonPath("$.teams.length()").value(2))
                .andExpect(jsonPath("$.teams[0].teamId").value(scene.sac().toString()))
                .andExpect(jsonPath("$.teams[0].teamName").value("SAC"))
                .andExpect(jsonPath("$.teams[0].ranges").isEmpty())
                .andExpect(jsonPath("$.teams[1].teamName").value("Ventas"));
        getWith(scene.admin(), schedule(scene)).andExpect(status().isOk());
    }

    @Test
    void replacingTheHoursOfAnAreaStoresThemSortedAndShowsThemInTheSchedule() throws Exception {
        Scene scene = scene();

        putJson(
                        scene.owner(),
                        hours(scene.sac()),
                        hoursBody(range(3, "15:00", "19:00"), range(1, "15:00", "19:00"), range(1, "09:00", "13:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].weekday").value(1))
                .andExpect(jsonPath("$[0].opens").value("09:00:00"))
                .andExpect(jsonPath("$[0].closes").value("13:00:00"))
                .andExpect(jsonPath("$[1].opens").value("15:00:00"))
                .andExpect(jsonPath("$[2].weekday").value(3));

        getWith(scene.owner(), schedule(scene))
                .andExpect(jsonPath("$.teams[0].ranges.length()").value(3))
                .andExpect(jsonPath("$.teams[0].ranges[2].weekday").value(3))
                .andExpect(jsonPath("$.teams[1].ranges").isEmpty());
    }

    @Test
    void anEmptyListClearsTheHoursAndTheAreaAttendsAlways() throws Exception {
        Scene scene = scene();
        putJson(scene.admin(), hours(scene.sac()), hoursBody(range(1, "09:00", "13:00")))
                .andExpect(status().isOk());

        putJson(scene.admin(), hours(scene.sac()), "{\"ranges\":[]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        getWith(scene.owner(), schedule(scene))
                .andExpect(jsonPath("$.teams[0].ranges").isEmpty());

        putJson(scene.owner(), hours(scene.ventas()), hoursBody(range(2, "10:00", "11:00")))
                .andExpect(status().isOk());
        putJson(scene.owner(), hours(scene.ventas()), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void theHoursAreCheckedAndAFailedChangeKeepsTheRangesThatWereThere() throws Exception {
        Scene scene = scene();
        putJson(scene.owner(), hours(scene.sac()), hoursBody(range(1, "09:00", "13:00")))
                .andExpect(status().isOk());

        assertInvalidHours(
                scene.owner(),
                scene.sac(),
                hoursBody(json("weekday", 1, "opens", null, "closes", "13:00")),
                "Completa la hora de inicio y de término.");
        assertInvalidHours(
                scene.owner(), scene.sac(), hoursBody(range(0, "09:00", "13:00")), "Elige un día de la semana.");
        assertInvalidHours(
                scene.owner(), scene.sac(), hoursBody(range(8, "09:00", "13:00")), "Elige un día de la semana.");
        assertInvalidHours(
                scene.owner(),
                scene.sac(),
                hoursBody(range(1, "13:00", "09:00")),
                "La hora de término debe ser posterior a la de inicio.");
        assertInvalidHours(
                scene.owner(),
                scene.sac(),
                hoursBody(range(1, "09:00", "13:00"), range(1, "12:00", "15:00")),
                "Los tramos de un mismo día no pueden cruzarse.");
        List<String> seven = new ArrayList<>();
        for (int hour = 0; hour < 7; hour++) {
            seven.add(range(1, String.format("%02d:00", hour), String.format("%02d:30", hour)));
        }
        assertInvalidHours(
                scene.owner(),
                scene.sac(),
                hoursBody(seven.toArray(String[]::new)),
                "Usa como máximo 6 tramos por día.");

        getWith(scene.owner(), schedule(scene))
                .andExpect(jsonPath("$.teams[0].ranges.length()").value(1))
                .andExpect(jsonPath("$.teams[0].ranges[0].opens").value("09:00:00"));
    }

    // Holidays

    @Test
    void holidaysAreAddedOncePerDayAndDeleted() throws Exception {
        Scene scene = scene();
        LocalDate day = day(30);

        String created = postJson(
                        scene.owner(),
                        holidays(scene.company()),
                        json("day", day.toString(), "name", "  Día de prueba  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.day").value(day.toString()))
                .andExpect(jsonPath("$.name").value("Día de prueba"))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID holiday = UUID.fromString(JsonPath.read(created, "$.id"));

        postJson(scene.owner(), holidays(scene.company()), json("day", day.toString(), "name", "Otro"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.day").value("Ya hay un feriado ese día."));
        getWith(scene.admin(), schedule(scene))
                .andExpect(jsonPath("$.holidays.length()").value(1))
                .andExpect(jsonPath("$.holidays[0].name").value("Día de prueba"));

        deleteWith(scene.owner(), HOLIDAYS + holiday).andExpect(status().isNoContent());
        getWith(scene.owner(), schedule(scene)).andExpect(jsonPath("$.holidays").isEmpty());
        deleteWith(scene.owner(), HOLIDAYS + holiday).andExpect(status().isNotFound());
    }

    @Test
    void holidayFieldsAreCheckedInSpanish() throws Exception {
        Scene scene = scene();
        String url = holidays(scene.company());

        postJson(scene.owner(), url, json("day", null, "name", "Feriado"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.day").value("Elige el día."));
        postJson(scene.owner(), url, json("day", day(30).toString(), "name", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre del feriado."));
        postJson(scene.owner(), url, json("day", day(30).toString(), "name", "a".repeat(121)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Usa como máximo 120 caracteres."));
        getWith(scene.owner(), schedule(scene)).andExpect(jsonPath("$.holidays").isEmpty());
    }

    // Time zone

    @Test
    void theTimeZoneChangesToAZoneOfTheListAndAnyOtherIsRefused() throws Exception {
        Scene scene = scene();
        String url = COMPANIES + scene.company() + "/time-zone";

        putJson(scene.owner(), url, json("timeZone", "Pacific/Easter"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("Pacific/Easter"));
        getWith(scene.owner(), schedule(scene)).andExpect(jsonPath("$.timeZone").value("Pacific/Easter"));

        for (String zone : List.of("Mars/Olympus", "", "Santiago")) {
            putJson(scene.owner(), url, json("timeZone", zone))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.timeZone").value("Elige una zona horaria de la lista."));
        }
        putJson(scene.owner(), url, json("timeZone", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.timeZone").value("Elige una zona horaria de la lista."));
        getWith(scene.owner(), schedule(scene)).andExpect(jsonPath("$.timeZone").value("Pacific/Easter"));
    }

    // Roles and tenants

    @Test
    void anAgentIsForbiddenOnEveryEndpoint() throws Exception {
        Scene scene = scene();
        postJson(scene.owner(), holidays(scene.company()), json("day", day(30).toString(), "name", "Feriado"))
                .andExpect(status().isCreated());
        UUID holiday = fixtures.read(
                scene.organization(), "SELECT id FROM holiday WHERE company_id = ?", UUID.class, scene.company());

        getWith(scene.agent(), schedule(scene)).andExpect(status().isForbidden());
        putJson(scene.agent(), hours(scene.sac()), hoursBody(range(1, "09:00", "13:00")))
                .andExpect(status().isForbidden());
        postJson(scene.agent(), holidays(scene.company()), json("day", day(31).toString(), "name", "Intruso"))
                .andExpect(status().isForbidden());
        deleteWith(scene.agent(), HOLIDAYS + holiday).andExpect(status().isForbidden());
        putJson(scene.agent(), COMPANIES + scene.company() + "/time-zone", json("timeZone", "UTC"))
                .andExpect(status().isForbidden());

        getWith(scene.owner(), schedule(scene))
                .andExpect(jsonPath("$.holidays.length()").value(1))
                .andExpect(jsonPath("$.timeZone").value("America/Santiago"))
                .andExpect(jsonPath("$.teams[0].ranges").isEmpty());
    }

    @Test
    void anAnonymousVisitorIsNotAuthenticated() throws Exception {
        Scene scene = scene();

        mvc.perform(get(schedule(scene)).with(panel())).andExpect(status().isUnauthorized());
    }

    @Test
    void idsOfAnotherOrganizationAreNotFoundAndChangeNothing() throws Exception {
        Scene scene = scene();

        getWith(scene.owner(), COMPANIES + scene.otherCompany() + "/schedule")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value(NOT_FOUND));
        putJson(scene.owner(), hours(scene.otherTeam()), hoursBody(range(1, "09:00", "13:00")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value(NOT_FOUND));
        postJson(scene.owner(), holidays(scene.otherCompany()), json("day", day(30).toString(), "name", "Intrusa"))
                .andExpect(status().isNotFound());
        deleteWith(scene.owner(), HOLIDAYS + scene.otherHoliday()).andExpect(status().isNotFound());
        putJson(scene.owner(), COMPANIES + scene.otherCompany() + "/time-zone", json("timeZone", "UTC"))
                .andExpect(status().isNotFound());

        assertThat(fixtures.read(
                        scene.otherOrganization(),
                        "SELECT count(*) FROM holiday WHERE id = ?",
                        Long.class,
                        scene.otherHoliday()))
                .isOne();
        assertThat(fixtures.read(
                        scene.otherOrganization(),
                        "SELECT count(*) FROM team_hours WHERE team_id = ?",
                        Long.class,
                        scene.otherTeam()))
                .isZero();
    }

    @Test
    void theChangesNeedTheCsrfToken() throws Exception {
        Scene scene = scene();
        postJson(scene.owner(), holidays(scene.company()), json("day", day(30).toString(), "name", "Feriado"))
                .andExpect(status().isCreated());
        UUID holiday = fixtures.read(
                scene.organization(), "SELECT id FROM holiday WHERE company_id = ?", UUID.class, scene.company());

        mvc.perform(put(hours(scene.sac()))
                        .with(panel())
                        .cookie(scene.owner())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hoursBody(range(1, "09:00", "13:00"))))
                .andExpect(status().isForbidden());
        mvc.perform(post(holidays(scene.company()))
                        .with(panel())
                        .cookie(scene.owner())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("day", day(31).toString(), "name", "Sin token")))
                .andExpect(status().isForbidden());
        mvc.perform(delete(HOLIDAYS + holiday).with(panel()).cookie(scene.owner()))
                .andExpect(status().isForbidden());
        mvc.perform(put(COMPANIES + scene.company() + "/time-zone")
                        .with(panel())
                        .cookie(scene.owner())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("timeZone", "UTC")))
                .andExpect(status().isForbidden());

        getWith(scene.owner(), schedule(scene))
                .andExpect(jsonPath("$.holidays.length()").value(1))
                .andExpect(jsonPath("$.timeZone").value("America/Santiago"))
                .andExpect(jsonPath("$.teams[0].ranges").isEmpty());
    }

    // Helpers

    private static String schedule(Scene scene) {
        return COMPANIES + scene.company() + "/schedule";
    }

    private static String holidays(UUID company) {
        return COMPANIES + company + "/holidays";
    }

    private static String hours(UUID team) {
        return TEAMS + team + "/hours";
    }

    private static LocalDate day(int plusDays) {
        return LocalDate.now(SANTIAGO).plusDays(plusDays);
    }

    private static String range(int weekday, String opens, String closes) {
        return json("weekday", weekday, "opens", opens, "closes", closes);
    }

    private static String hoursBody(String... ranges) {
        return "{\"ranges\":[" + String.join(",", ranges) + "]}";
    }

    private void assertInvalidHours(Cookie session, UUID team, String body, String message) throws Exception {
        putJson(session, hours(team), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.ranges").value(message));
    }

    private ResultActions getWith(Cookie session, String url) throws Exception {
        return mvc.perform(get(url).with(panel()).cookie(session));
    }

    private ResultActions postJson(Cookie session, String url, String body) throws Exception {
        return mvc.perform(post(url)
                .with(panel())
                .with(csrf())
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions putJson(Cookie session, String url, String body) throws Exception {
        return mvc.perform(put(url).with(panel())
                .with(csrf())
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions deleteWith(Cookie session, String url) throws Exception {
        return mvc.perform(delete(url).with(panel()).with(csrf()).cookie(session));
    }

    private static RequestPostProcessor panel() {
        return request -> {
            request.setServerName(PANEL_HOST);
            return request;
        };
    }

    private Cookie login(MemberView member) throws Exception {
        MvcResult result = mvc.perform(post("/api/panel/session")
                        .with(panel())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("email", member.email(), "password", TestTeams.PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("READY"))
                .andReturn();
        return result.getResponse().getCookie("SESSION");
    }

    /**
     * One company with two areas (SAC and Ventas), an owner, an admin and an agent, and in another organization a
     * company with an area and a holiday.
     */
    private Scene scene() throws Exception {
        UUID organization = fixtures.organization();
        MemberView ownerMember = fixtures.member(organization, Role.OWNER);
        Actor owner = ConversationFixtures.actorOf(organization, ownerMember);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, owner, company, "SAC");
        UUID ventas = fixtures.team(organization, owner, company, "Ventas");
        MemberView admin = fixtures.member(organization, Role.ADMIN);
        MemberView agent = fixtures.member(organization, Role.AGENT);

        UUID otherOrganization = fixtures.organization();
        MemberView otherOwner = fixtures.member(otherOrganization, Role.OWNER);
        Actor otherActor = ConversationFixtures.actorOf(otherOrganization, otherOwner);
        UUID otherCompany = fixtures.company(otherOrganization);
        UUID otherTeam = fixtures.team(otherOrganization, otherActor, otherCompany, "Ajena");
        Holiday otherHoliday = TenantContext.callAs(
                otherOrganization, () -> hours.addHoliday(otherActor, otherCompany, day(5), "Feriado ajeno"));

        return new Scene(
                organization,
                company,
                sac,
                ventas,
                login(ownerMember),
                login(admin),
                login(agent),
                otherOrganization,
                otherCompany,
                otherTeam,
                otherHoliday.id());
    }

    private record Scene(
            UUID organization,
            UUID company,
            UUID sac,
            UUID ventas,
            Cookie owner,
            Cookie admin,
            Cookie agent,
            UUID otherOrganization,
            UUID otherCompany,
            UUID otherTeam,
            UUID otherHoliday) {}
}
