package cl.relay.widget.internal;

import static cl.relay.support.ConversationFixtures.PANEL_HOST;
import static cl.relay.support.ConversationFixtures.WIDGET_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.schedule.HoursRange;
import cl.relay.schedule.OpeningHours;
import cl.relay.structure.ChannelView;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.socket.WebSocketExtension;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * The status of each area of a channel, as the widget reads it when it loads: CLOSED outside the area's hours or on a
 * holiday of the company (dates and hours in the company's zone), NO_AGENTS when nobody who may take the area on that
 * site is connected to the panel, AVAILABLE otherwise. Each test moves the clock, so the hours are read at known times.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class WidgetAvailabilityApiTest {

    private static final String CHANNELS = "/api/widget/channels/";
    private static final String PANEL_ORIGIN = "https://app.localhost";
    private static final String WIDGET_ORIGIN = "https://widget.localhost";
    private static final long WAIT_SECONDS = 5;

    @LocalServerPort
    private int port;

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

    @Autowired
    private MovableClock clock;

    private ConversationFixtures fixtures;
    private WebSocketStompClient stomp;
    private final List<StompSession> sockets = new ArrayList<>();

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
        stomp = new WebSocketStompClient(new HostClient());
    }

    @AfterEach
    void closeSockets() {
        for (StompSession session : sockets) {
            if (session.isConnected()) {
                session.disconnect();
            }
        }
    }

    @Test
    void withoutHoursAndWithNobodyConnectedTheAreasWaitForAnAgent() throws Exception {
        Scene scene = scene();

        assertThat(statuses(scene)).containsEntry(scene.sac(), "NO_AGENTS").containsEntry(scene.ventas(), "NO_AGENTS");
    }

    @Test
    void aMemberOfTheAreaConnectedToThePanelMakesItAvailable() throws Exception {
        Scene scene = scene();

        connectPanel(scene.areaAgent());

        assertThat(statuses(scene)).containsEntry(scene.sac(), "AVAILABLE").containsEntry(scene.ventas(), "NO_AGENTS");
    }

    @Test
    void aManagerConnectedMakesEveryAreaAvailable() throws Exception {
        Scene scene = scene();

        connectPanel(scene.ownerMember());

        assertThat(statuses(scene)).containsEntry(scene.sac(), "AVAILABLE").containsEntry(scene.ventas(), "AVAILABLE");
    }

    @Test
    void anAgentWhoDoesNotCoverTheAreaOrItsSiteDoesNotMakeItAvailable() throws Exception {
        Scene scene = scene();

        connectPanel(scene.ventasAgent());
        assertThat(statuses(scene)).containsEntry(scene.sac(), "NO_AGENTS").containsEntry(scene.ventas(), "AVAILABLE");

        // SAC, but only on Norte: the channel of Centro is not theirs
        connectPanel(scene.norteAgent());
        assertThat(statuses(scene)).containsEntry(scene.sac(), "NO_AGENTS");
    }

    @Test
    void aMemberOfAnotherOrganizationConnectedDoesNotCount() throws Exception {
        Scene scene = scene();
        UUID otherOrganization = fixtures.organization();
        MemberView outsider = fixtures.member(otherOrganization, Role.OWNER);

        connectPanel(outsider);

        assertThat(statuses(scene)).containsEntry(scene.sac(), "NO_AGENTS");
    }

    @Test
    void aHolidayOfTheCompanyClosesEveryAreaWhateverTheHoursSay() throws Exception {
        Scene scene = scene();
        connectPanel(scene.areaAgent());
        setHours(scene, scene.sac(), allWeek());

        addHoliday(scene, scene.today());

        assertThat(statuses(scene)).containsEntry(scene.sac(), "CLOSED").containsEntry(scene.ventas(), "CLOSED");
    }

    @Test
    void holidaysAreDatesOfTheCompanysZoneNotOfUtc() throws Exception {
        Scene scene = scene();
        connectPanel(scene.areaAgent());
        // 22:30 in Santiago is already tomorrow in UTC
        at(scene, LocalTime.of(22, 30));

        addHoliday(scene, scene.today().plusDays(1));
        assertThat(statuses(scene)).containsEntry(scene.sac(), "AVAILABLE");

        addHoliday(scene, scene.today());
        assertThat(statuses(scene)).containsEntry(scene.sac(), "CLOSED");
    }

    @Test
    void aRangeOfAnotherWeekdayClosesTheAreaAtAnyTimeOfToday() throws Exception {
        Scene scene = scene();
        connectPanel(scene.areaAgent());
        int tomorrow = scene.today().plusDays(1).getDayOfWeek().getValue();

        setHours(scene, scene.sac(), hour(tomorrow, "00:00", "23:59:59"));

        assertThat(statuses(scene)).containsEntry(scene.sac(), "CLOSED");
    }

    @Test
    void theTimesOfTodayDecideWhetherAnAreaIsOpen() throws Exception {
        Scene scene = scene();
        connectPanel(scene.areaAgent());
        int today = scene.today().getDayOfWeek().getValue();
        setHours(scene, scene.sac(), hour(today, "09:00", "11:00"), hour(today, "13:00", "15:00"));

        at(scene, LocalTime.of(12, 0));
        assertThat(statuses(scene)).containsEntry(scene.sac(), "CLOSED");
        at(scene, LocalTime.of(9, 0));
        assertThat(statuses(scene)).containsEntry(scene.sac(), "AVAILABLE");
        at(scene, LocalTime.of(11, 0));
        assertThat(statuses(scene)).containsEntry(scene.sac(), "CLOSED");
        at(scene, LocalTime.of(13, 0));
        assertThat(statuses(scene)).containsEntry(scene.sac(), "AVAILABLE");
        at(scene, LocalTime.of(15, 0));
        assertThat(statuses(scene)).containsEntry(scene.sac(), "CLOSED");
    }

    @Test
    void rangesCoveringEveryDayAttendAllDayWhileSomeoneIsConnected() throws Exception {
        Scene scene = scene();
        setHours(scene, scene.sac(), allWeek());

        assertThat(statuses(scene)).containsEntry(scene.sac(), "NO_AGENTS");

        connectPanel(scene.areaAgent());
        for (LocalTime time : List.of(LocalTime.MIDNIGHT, LocalTime.NOON, LocalTime.of(23, 59, 58))) {
            at(scene, time);
            assertThat(statuses(scene)).as("at %s", time).containsEntry(scene.sac(), "AVAILABLE");
        }
    }

    // Helpers

    /** The statuses of the teams of the channel, by team id. */
    private Map<UUID, String> statuses(Scene scene) throws Exception {
        String body = mvc.perform(get(CHANNELS + scene.channel().publicKey()).with(widget()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Map<String, String>> teams = JsonPath.read(body, "$.teams");
        return teams.stream()
                .collect(Collectors.toMap(team -> UUID.fromString(team.get("id")), team -> team.get("status")));
    }

    private void setHours(Scene scene, UUID team, HoursRange... ranges) {
        TenantContext.runAs(scene.organization(), () -> {
            hours.replaceHours(scene.owner(), team, List.of(ranges));
        });
    }

    private void addHoliday(Scene scene, LocalDate day) {
        TenantContext.runAs(scene.organization(), () -> {
            hours.addHoliday(scene.owner(), scene.company(), day, "Feriado de prueba");
        });
    }

    /** Moves the clock to that time today, in the company's zone. */
    private void at(Scene scene, LocalTime time) {
        clock.moveTo(scene.today().atTime(time).atZone(scene.zone()).toInstant());
    }

    private static HoursRange[] allWeek() {
        List<HoursRange> week = new ArrayList<>();
        for (int weekday = 1; weekday <= 7; weekday++) {
            week.add(new HoursRange(weekday, LocalTime.MIDNIGHT, LocalTime.of(23, 59, 59)));
        }
        return week.toArray(HoursRange[]::new);
    }

    private static HoursRange hour(int weekday, String opens, String closes) {
        return new HoursRange(weekday, LocalTime.parse(opens), LocalTime.parse(closes));
    }

    /** Logs a member in on the panel and keeps their socket open, which is what makes them connected. */
    private void connectPanel(MemberView member) throws Exception {
        Cookie session = login(member);
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.set(HostClient.HOST_MARKER, PANEL_HOST);
        handshake.set(HttpHeaders.ORIGIN, PANEL_ORIGIN);
        handshake.set(HttpHeaders.COOKIE, session.getName() + "=" + session.getValue());
        StompSession socket = stomp.connectAsync(
                        "ws://localhost:" + port + "/ws/panel",
                        handshake,
                        new StompHeaders(),
                        new StompSessionHandlerAdapter() {})
                .get(WAIT_SECONDS, TimeUnit.SECONDS);
        sockets.add(socket);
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

    private static RequestPostProcessor panel() {
        return request -> {
            request.setServerName(PANEL_HOST);
            return request;
        };
    }

    private static RequestPostProcessor widget() {
        return request -> {
            request.setServerName(WIDGET_HOST);
            return request;
        };
    }

    /**
     * An organization with two sites (Centro, Norte) and two areas (SAC, Ventas); the channel of Centro offers both.
     * Members: an owner, an agent of SAC on every site, an agent of Ventas and an agent of SAC on Norte only. The clock
     * starts at noon today in the company's zone.
     */
    private Scene scene() {
        UUID organization = fixtures.organization();
        MemberView ownerMember = fixtures.member(organization, Role.OWNER);
        Actor owner = ConversationFixtures.actorOf(organization, ownerMember);
        UUID company = fixtures.company(organization);
        ZoneId zone = ZoneId.of(
                fixtures.read(organization, "SELECT time_zone FROM company WHERE id = ?", String.class, company));
        UUID sac = fixtures.team(organization, owner, company, "SAC");
        UUID ventas = fixtures.team(organization, owner, company, "Ventas");
        SiteView centro = fixtures.site(organization, owner, company, "Centro");
        SiteView norte = fixtures.site(organization, owner, company, "Norte");
        ChannelView channel = fixtures.channel(organization, owner, centro.id(), List.of(sac, ventas));

        MemberView areaAgent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, areaAgent, sac, null);
        MemberView ventasAgent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, ventasAgent, ventas, null);
        MemberView norteAgent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, norteAgent, sac, norte.id());

        Scene scene = new Scene(
                organization,
                owner,
                ownerMember,
                company,
                zone,
                LocalDate.now(zone),
                sac,
                ventas,
                channel,
                areaAgent,
                ventasAgent,
                norteAgent);
        at(scene, LocalTime.NOON);
        return scene;
    }

    private record Scene(
            UUID organization,
            Actor owner,
            MemberView ownerMember,
            UUID company,
            ZoneId zone,
            LocalDate today,
            UUID sac,
            UUID ventas,
            ChannelView channel,
            MemberView areaAgent,
            MemberView ventasAgent,
            MemberView norteAgent) {}

    /**
     * The clock of the availability: moved by the tests, so the hours are read at a known time. It replaces the system
     * clock of this context only.
     */
    static final class MovableClock extends Clock {

        private volatile Instant now = Instant.now();

        void moveTo(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException("The test clock has a fixed zone");
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MovableClockConfig {

        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock();
        }
    }

    /** Spring's client drops the Host header it is given, so the host travels under a marker and is moved into Host. */
    private static final class HostClient extends StandardWebSocketClient {

        static final String HOST_MARKER = "X-Test-Host";

        @Override
        protected CompletableFuture<WebSocketSession> executeInternal(
                WebSocketHandler handler,
                HttpHeaders headers,
                URI uri,
                List<String> subProtocols,
                List<WebSocketExtension> extensions,
                Map<String, Object> attributes) {
            List<String> host = headers.remove(HOST_MARKER);
            if (host != null) {
                headers.put(HttpHeaders.HOST, host);
            }
            return super.executeInternal(handler, headers, uri, subProtocols, extensions, attributes);
        }
    }
}
