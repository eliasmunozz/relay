package cl.relay.realtime.internal;

import static cl.relay.support.ConversationFixtures.PANEL_HOST;
import static cl.relay.support.ConversationFixtures.WIDGET_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.conversations.WidgetConversations;
import cl.relay.conversations.WidgetConversations.StartRequest;
import cl.relay.conversations.WidgetConversations.Started;
import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberStatus;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.realtime.Destinations;
import cl.relay.structure.ChannelView;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.socket.WebSocketExtension;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * The two STOMP endpoints on a real port: the Host header picks the host's chain, the Origin must be the host's own,
 * CONNECT authenticates (session cookie on the panel, token on the widget), and every SUBSCRIBE is authorized. Nothing
 * may be sent by clients.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class StompSecurityTest {

    private static final String PANEL_ORIGIN = "https://app.localhost";
    private static final String WIDGET_ORIGIN = "https://widget.localhost";
    private static final long WAIT_SECONDS = 5;
    private static final String PANEL_CONVERSATIONS = "/api/panel/conversations";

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
    private WidgetConversations widget;

    @Autowired
    private JdbcClient jdbc;

    /** The sockets' periodic check, run here on demand. */
    @Autowired
    private SocketRegistry registry;

    /** The simple broker, whose registry tells which destinations have subscribers. */
    @Autowired
    private SimpleBrokerMessageHandler broker;

    @Autowired
    private SimpUserRegistry socketUsers;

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

    // Widget

    @Test
    void aVisitorWithoutATokenCannotConnect() throws Exception {
        scene();
        ClientHandler noToken = new ClientHandler();
        assertRefused(connectAsync("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, null, noToken), noToken);
        ClientHandler badToken = new ClientHandler();
        assertRefused(connectAsync("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, "token-falso", badToken), badToken);
    }

    @Test
    void aVisitorFollowsItsOwnConversationAndGetsOnlyThePublicFields() throws Exception {
        Scene scene = scene();
        Started mine = start(scene, scene.canalCentro(), scene.sac(), "Hola, pedido dañado");
        Socket visitor = open("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, mine.token());

        Channel topic = subscribe(
                visitor, "/topic/visitor.conversation." + mine.conversation().id());
        postAs(
                        scene.siteCookie(),
                        PANEL_CONVERSATIONS + "/" + mine.conversation().id() + "/messages",
                        json("body", "Ya lo reviso"))
                .andExpect(status().isCreated());

        String event = topic.next();
        assertThat(JsonPath.<String>read(event, "$.type")).isEqualTo("message");
        assertThat(JsonPath.<String>read(event, "$.message.body")).isEqualTo("Ya lo reviso");
        assertThat(JsonPath.<String>read(event, "$.message.senderName")).isEqualTo("Persona");
        assertThat(JsonPath.<String>read(event, "$.status")).isEqualTo("ASSIGNED");
        assertThat(event).doesNotContain("senderMemberId").doesNotContain("assignedMemberId");
    }

    @Test
    void aVisitorCannotFollowAnotherVisitorsConversation() throws Exception {
        Scene scene = scene();
        Started ana = start(scene, scene.canalCentro(), scene.sac(), "Soy Ana");
        Started other = start(scene, scene.canalCentro(), scene.sac(), "Soy otra persona");
        Socket visitor = open("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, other.token());

        assertSubscriptionRefused(
                visitor, "/topic/visitor.conversation." + ana.conversation().id());
    }

    @Test
    void aVisitorCannotSendAnything() throws Exception {
        Scene scene = scene();
        Started mine = start(scene, scene.canalCentro(), scene.sac(), "Hola");
        Socket visitor = open("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, mine.token());

        visitor.session().send("/app/anything", "{}".getBytes(StandardCharsets.UTF_8));
        assertThat(visitor.handler().errors.poll(WAIT_SECONDS, TimeUnit.SECONDS))
                .as("SEND is refused")
                .isNotNull();
    }

    @Test
    void aVisitorCannotSendIntoATopic() throws Exception {
        Scene scene = scene();
        Started mine = start(scene, scene.canalCentro(), scene.sac(), "Hola");
        Socket visitor = open("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, mine.token());

        visitor.session()
                .send(
                        "/topic/visitor.conversation." + mine.conversation().id(),
                        "{\"body\":\"Hola\"}".getBytes(StandardCharsets.UTF_8));
        assertThat(visitor.handler().errors.poll(WAIT_SECONDS, TimeUnit.SECONDS))
                .as("SEND to a topic is refused")
                .isNotNull();
    }

    @Test
    void theWidgetSocketAcceptsOnlyTheWidgetOrigin() throws Exception {
        Scene scene = scene();
        Started mine = start(scene, scene.canalCentro(), scene.sac(), "Hola");
        ClientHandler evil = new ClientHandler();
        assertRefused(connectAsync("/ws/widget", WIDGET_HOST, "https://evil.example", null, mine.token(), evil), evil);
        ClientHandler panelOrigin = new ClientHandler();
        assertRefused(
                connectAsync("/ws/widget", WIDGET_HOST, PANEL_ORIGIN, null, mine.token(), panelOrigin), panelOrigin);
    }

    @Test
    void theWidgetSocketExistsOnlyOnTheWidgetHost() throws Exception {
        Scene scene = scene();
        Started mine = start(scene, scene.canalCentro(), scene.sac(), "Hola");
        ClientHandler handler = new ClientHandler();
        assertRefused(connectAsync("/ws/widget", PANEL_HOST, PANEL_ORIGIN, null, mine.token(), handler), handler);
    }

    // Panel

    @Test
    void thePanelSocketNeedsASession() throws Exception {
        scene();
        ClientHandler anonymous = new ClientHandler();
        assertRefused(connectAsync("/ws/panel", PANEL_HOST, PANEL_ORIGIN, null, null, anonymous), anonymous);
        ClientHandler forged = new ClientHandler();
        assertRefused(connectAsync("/ws/panel", PANEL_HOST, PANEL_ORIGIN, "SESSION=no-existe", null, forged), forged);
    }

    @Test
    void thePanelSocketAcceptsOnlyThePanelOrigin() throws Exception {
        Scene scene = scene();
        ClientHandler handler = new ClientHandler();
        assertRefused(
                connectAsync("/ws/panel", PANEL_HOST, WIDGET_ORIGIN, cookieHeader(scene.ownerCookie()), null, handler),
                handler);
    }

    @Test
    void theOwnerHearsWhatVisitorsWriteInItsOwnQueue() throws Exception {
        Scene scene = scene();
        Socket owner = open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.ownerCookie(), null);
        Channel events = subscribeEvents(owner);

        visitorWrites(scene, scene.c1(), "Sigo esperando");

        String event = events.next();
        assertThat(JsonPath.<String>read(event, "$.type")).isEqualTo("message");
        assertThat(JsonPath.<String>read(event, "$.message.body")).isEqualTo("Sigo esperando");
        assertThat(JsonPath.<String>read(event, "$.conversation.id"))
                .isEqualTo(scene.c1().toString());
        assertThat(JsonPath.<String>read(event, "$.conversation.status")).isEqualTo("WAITING");
    }

    @Test
    void aMemberSubscribesOnlyToItsOwnQueue() throws Exception {
        Scene scene = scene();
        for (String destination : List.of(
                "/topic/inbox." + scene.sac() + "." + scene.centro(),
                "/topic/conversation." + scene.c1(),
                "/topic/visitor.conversation." + scene.c1(),
                "/queue/events",
                "/queue/events-user" + UUID.randomUUID(),
                "/user/queue/other",
                "/user/" + "member:" + scene.areaMember() + "/queue/events")) {
            assertSubscriptionRefused(
                    open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.siteCookie(), null), destination);
        }
    }

    @Test
    void anAgentHearsOfNewWaitingConversationsOfItsAreas() throws Exception {
        Scene scene = scene();
        Socket area = open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.areaCookie(), null);
        Channel events = subscribeEvents(area);

        Started newcomer = start(scene, scene.canalNorte(), scene.sac(), "Llegué por la web");

        String event = events.next();
        assertThat(JsonPath.<String>read(event, "$.conversation.id"))
                .isEqualTo(newcomer.conversation().id().toString());
        assertThat(JsonPath.<String>read(event, "$.conversation.status")).isEqualTo("WAITING");
    }

    @Test
    void anAgentOfAnotherAreaHearsNothing() throws Exception {
        Scene scene = scene();
        Socket ventas = open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.ventasCookie(), null);
        Channel events = subscribeEvents(ventas);

        visitorWrites(scene, scene.c1(), "Solo para SAC");

        assertThat(events.received.poll(1, TimeUnit.SECONDS)).isNull();
    }

    /** Once a colleague takes it, the others of the area only learn that it left their list; never its messages. */
    @Test
    void aConversationTakenByAColleagueOnlyReachesTheOthersAsGone() throws Exception {
        Scene scene = scene();
        Socket colleague = open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.siteCookie(), null);
        Channel colleagueEvents = subscribeEvents(colleague);
        Socket taker = open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.areaCookie(), null);
        Channel takerEvents = subscribeEvents(taker);

        postAs(scene.areaCookie(), PANEL_CONVERSATIONS + "/" + scene.c1() + "/messages", json("body", "Yo lo tomo"))
                .andExpect(status().isCreated());
        visitorWrites(scene, scene.c1(), "Secreto: tarjeta terminada en 1234");

        for (int i = 0; i < 2; i++) {
            String event = colleagueEvents.next();
            assertThat(JsonPath.<String>read(event, "$.type")).isEqualTo("gone");
            assertThat(JsonPath.<String>read(event, "$.conversationId"))
                    .isEqualTo(scene.c1().toString());
            assertThat(event).doesNotContain("1234").doesNotContain("Yo lo tomo");
        }
        assertThat(takerEvents.next()).contains("Yo lo tomo");
        assertThat(takerEvents.next()).contains("terminada en 1234");
    }

    // Helpers

    /** Logs in a socket's client: connects, enables receipts. */
    private Socket open(String path, String host, String origin, @Nullable Cookie cookie, @Nullable String token)
            throws Exception {
        ClientHandler handler = new ClientHandler();
        StompSession session = connectAsync(
                        path, host, origin, cookie == null ? null : cookieHeader(cookie), token, handler)
                .get(WAIT_SECONDS, TimeUnit.SECONDS);
        sockets.add(session);
        return new Socket(session, handler);
    }

    private CompletableFuture<StompSession> connectAsync(
            String path,
            String host,
            String origin,
            @Nullable String cookie,
            @Nullable String token,
            StompSessionHandlerAdapter handler) {
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.set(HostClient.HOST_MARKER, host);
        handshake.set(HttpHeaders.ORIGIN, origin);
        if (cookie != null) {
            handshake.set(HttpHeaders.COOKIE, cookie);
        }
        StompHeaders connect = new StompHeaders();
        if (token != null) {
            connect.set("token", token);
        }
        return stomp.connectAsync("ws://localhost:" + port + path, handshake, connect, handler);
    }

    /**
     * A subscription whose messages are collected. The simple broker sends no RECEIPT for SUBSCRIBE, so the test waits
     * until the broker's registry holds the subscription: destinations are unique per test, so any subscriber will do.
     */
    private Channel subscribe(Socket socket, String destination) throws Exception {
        Channel channel = new Channel();
        socket.session().subscribe(destination, channel);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (broker.getSubscriptionRegistry()
                .findSubscriptions(subscriptionProbe(destination))
                .isEmpty()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("The broker did not register the subscription to " + destination);
            }
            Thread.sleep(10);
        }
        return channel;
    }

    /** Subscribes to the member's own queue and waits until the server has registered it. */
    private Channel subscribeEvents(Socket socket) throws Exception {
        int before = memberQueueSubscriptions();
        Channel channel = new Channel();
        socket.session().subscribe(Destinations.MEMBER_EVENTS, channel);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (memberQueueSubscriptions() <= before) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("The server did not register the subscription to the member queue");
            }
            Thread.sleep(10);
        }
        return channel;
    }

    private int memberQueueSubscriptions() {
        return socketUsers
                .findSubscriptions(sub -> Destinations.MEMBER_EVENTS.equals(sub.getDestination()))
                .size();
    }

    private static Message<byte[]> subscriptionProbe(String destination) {
        SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setDestination(destination);
        return MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
    }

    private void assertSubscriptionRefused(Socket socket, String destination) throws InterruptedException {
        Channel channel = new Channel();
        socket.session().subscribe(destination, channel);
        assertThat(socket.handler().errors.poll(WAIT_SECONDS, TimeUnit.SECONDS))
                .as("subscription refused: %s", destination)
                .isNotNull();
        assertThat(channel.received).as("nothing delivered for %s", destination).isEmpty();
    }

    /**
     * Spring's client drops the Host header it is given (it owns that header), so the tests send the host under a marker
     * header and this client moves it into Host once the headers are copied. Tomcat then sends that Host, which is what
     * the server picks the host's chain from.
     */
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

    /** The connection was refused: the handshake or CONNECT failed, or the server closed it or sent ERROR. */
    private void assertRefused(CompletableFuture<StompSession> connecting, ClientHandler handler) throws Exception {
        boolean refused;
        try {
            StompSession session = connecting.get(WAIT_SECONDS, TimeUnit.SECONDS);
            sockets.add(session);
            refused = handler.errors.poll(WAIT_SECONDS, TimeUnit.SECONDS) != null || !session.isConnected();
        } catch (ExecutionException e) {
            refused = true;
        } catch (TimeoutException e) {
            refused = handler.errors.poll(WAIT_SECONDS, TimeUnit.SECONDS) != null;
        }
        assertThat(refused).as("connection refused").isTrue();
    }

    private Started start(Scene scene, ChannelView channel, UUID team, String message) {
        return widget.start(channel.publicKey(), null, new StartRequest(team, null, null, null, message));
    }

    private static String cookieHeader(Cookie cookie) {
        return cookie.getName() + "=" + cookie.getValue();
    }

    @Test
    void aDisabledMemberLosesTheOpenSocketAtTheNextRevalidation() throws Exception {
        Scene scene = scene();
        Socket area = open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.areaCookie(), null);
        subscribeEvents(area);

        TenantContext.runAs(
                scene.organization(),
                () -> administration.changeStatus(
                        Actor.platform(scene.organization()), scene.areaMember(), MemberStatus.DISABLED));
        registry.revalidate();

        assertThat(awaitClosed(area.session()))
                .as("the socket of a disabled member is closed")
                .isTrue();
    }

    @Test
    void anExpiredVisitorTokenLosesTheOpenSocketAtTheNextRevalidation() throws Exception {
        Scene scene = scene();
        Started mine = start(scene, scene.canalCentro(), scene.sac(), "Hola");
        Socket visitor = open("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, mine.token());
        subscribe(visitor, "/topic/visitor.conversation." + mine.conversation().id());
        UUID tokenId = fixtures.read(
                scene.organization(),
                "SELECT visitor_token_id FROM conversation WHERE id = ?",
                UUID.class,
                mine.conversation().id());
        fixtures.write(
                scene.organization(),
                "UPDATE visitor_token SET expires_at = now() - interval '1 minute' WHERE id = ?",
                tokenId);
        registry.revalidate();

        assertThat(awaitClosed(visitor.session()))
                .as("the socket of an expired token is closed")
                .isTrue();
    }

    private static boolean awaitClosed(StompSession session) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (session.isConnected()) {
            if (System.nanoTime() > deadline) {
                return false;
            }
            Thread.sleep(10);
        }
        return true;
    }

    /** Writes as a visitor of the conversation, through the widget API with its token. */
    private void visitorWrites(Scene scene, UUID conversation, String body) throws Exception {
        mvc.perform(post("/api/widget/conversations/" + conversation + "/messages")
                        .with(widgetHost())
                        .header("X-Visitor-Token", scene.c1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("body", body)))
                .andExpect(status().isCreated());
    }

    private ResultActions postAs(Cookie session, String url, String body) throws Exception {
        return mvc.perform(post(url)
                .with(panel())
                .with(csrf())
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Cookie login(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/panel/session")
                        .with(panel())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("email", email, "password", TestTeams.PASSWORD)))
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

    private static RequestPostProcessor widgetHost() {
        return request -> {
            request.setServerName(WIDGET_HOST);
            return request;
        };
    }

    /**
     * An organization with two sites (Centro, Norte) and two areas (SAC, Ventas); channels on Centro (SAC and Ventas)
     * and on Norte (SAC); three members (owner, area agent, site agent) and a Ventas agent. Conversation c1 is a
     * visitor's waiting conversation on Centro, through the channel of Centro.
     */
    private Scene scene() throws Exception {
        UUID organization = fixtures.organization();
        MemberView ownerMember = fixtures.member(organization, Role.OWNER);
        Actor owner = ConversationFixtures.actorOf(organization, ownerMember);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, owner, company, "SAC");
        UUID ventas = fixtures.team(organization, owner, company, "Ventas");
        SiteView centro = fixtures.site(organization, owner, company, "Centro");
        SiteView norte = fixtures.site(organization, owner, company, "Norte");
        ChannelView canalCentro = fixtures.channel(organization, owner, centro.id(), List.of(sac, ventas));
        ChannelView canalNorte = fixtures.channel(organization, owner, norte.id(), List.of(sac));

        MemberView areaAgent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, areaAgent, sac, null);
        MemberView siteAgent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, siteAgent, sac, centro.id());
        MemberView ventasAgent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, ventasAgent, ventas, null);

        Started c1 =
                widget.start(canalCentro.publicKey(), null, new StartRequest(sac, null, null, null, "Pedido dañado"));
        return new Scene(
                organization,
                login(ownerMember.email()),
                login(areaAgent.email()),
                login(siteAgent.email()),
                login(ventasAgent.email()),
                sac,
                ventas,
                centro.id(),
                norte.id(),
                canalCentro,
                canalNorte,
                c1,
                areaAgent.id());
    }

    private record Scene(
            UUID organization,
            Cookie ownerCookie,
            Cookie areaCookie,
            Cookie siteCookie,
            Cookie ventasCookie,
            UUID sac,
            UUID ventas,
            UUID centro,
            UUID norte,
            ChannelView canalCentro,
            ChannelView canalNorte,
            Started started1,
            UUID areaMember) {

        UUID c1() {
            return started1.conversation().id();
        }

        String c1Token() {
            return started1.token();
        }
    }

    private record Socket(StompSession session, ClientHandler handler) {}

    /** What a session hears about its connection: ERROR frames, exceptions and transport failures. */
    private static final class ClientHandler extends StompSessionHandlerAdapter {

        final BlockingQueue<String> errors = new LinkedBlockingQueue<>();

        @Override
        public void handleException(
                StompSession session,
                @Nullable StompCommand command,
                StompHeaders headers,
                byte[] payload,
                Throwable exception) {
            errors.add(String.valueOf(command) + ": " + exception);
        }

        @Override
        public void handleTransportError(StompSession session, Throwable exception) {
            errors.add("transport: " + exception);
        }
    }

    /** The messages of one subscription, in order. */
    private static final class Channel implements StompFrameHandler {

        final BlockingQueue<String> received = new LinkedBlockingQueue<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            // Raw bytes whatever the content type (the server sends JSON): the client passes byte[] through
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, @Nullable Object payload) {
            received.add(
                    payload instanceof byte[] bytes
                            ? new String(bytes, StandardCharsets.UTF_8)
                            : String.valueOf(payload));
        }

        String next() throws InterruptedException {
            String message = received.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertThat(message).as("a message within %s seconds", WAIT_SECONDS).isNotNull();
            return message;
        }
    }
}
