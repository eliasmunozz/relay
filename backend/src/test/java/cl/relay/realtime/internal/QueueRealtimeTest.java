package cl.relay.realtime.internal;

import static cl.relay.support.ConversationFixtures.PANEL_HOST;
import static cl.relay.support.ConversationFixtures.WIDGET_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.conversations.WidgetConversations;
import cl.relay.conversations.WidgetConversations.StartRequest;
import cl.relay.conversations.WidgetConversations.Started;
import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.NewMember;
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
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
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
 * What the queue sends over STOMP when a conversation changes hands: each member's own queue gets the note and the
 * state (or only "gone", for a colleague who may no longer see it), and the visitor's topic gets the state, never a
 * system note.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class QueueRealtimeTest {

    private static final String PANEL_ORIGIN = "https://app.localhost";
    private static final String WIDGET_ORIGIN = "https://widget.localhost";
    private static final long WAIT_SECONDS = 5;
    private static final String CONVERSATIONS = "/api/panel/conversations";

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

    @Test
    void theOwnerHearsTheNoteOfATakingAndAColleagueOnlyLosesTheConversation() throws Exception {
        Scene scene = scene();
        Channel owner = subscribeEvents(open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.ownerCookie(), null));
        Channel colleague = subscribeEvents(open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.siteCookie(), null));

        act(scene.areaCookie(), "take", scene.c1()).andExpect(status().isOk());

        String ownerEvent = owner.next();
        assertThat(JsonPath.<String>read(ownerEvent, "$.type")).isEqualTo("message");
        assertThat(JsonPath.<String>read(ownerEvent, "$.message.senderType")).isEqualTo("SYSTEM");
        assertThat(JsonPath.<String>read(ownerEvent, "$.message.body")).isEqualTo("Ana Área tomó la conversación.");
        assertThat(JsonPath.<String>read(ownerEvent, "$.conversation.status")).isEqualTo("ASSIGNED");

        String goneEvent = colleague.next();
        assertThat(JsonPath.<String>read(goneEvent, "$.type")).isEqualTo("gone");
        assertThat(JsonPath.<String>read(goneEvent, "$.conversationId"))
                .isEqualTo(scene.c1().toString());
        assertThat(goneEvent).doesNotContain("tomó").doesNotContain("Pedido dañado");
        assertThat(colleague.received.poll(1, TimeUnit.SECONDS))
                .as("the colleague gets nothing more for it")
                .isNull();
    }

    @Test
    void aReleasedConversationComesBackInFullToTheColleague() throws Exception {
        Scene scene = scene();
        Channel owner = subscribeEvents(open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.ownerCookie(), null));
        Channel colleague = subscribeEvents(open("/ws/panel", PANEL_HOST, PANEL_ORIGIN, scene.siteCookie(), null));
        act(scene.areaCookie(), "take", scene.c1()).andExpect(status().isOk());
        assertThat(JsonPath.<String>read(colleague.next(), "$.type")).isEqualTo("gone");
        owner.next();

        act(scene.areaCookie(), "release", scene.c1()).andExpect(status().isOk());

        String back = colleague.next();
        assertThat(JsonPath.<String>read(back, "$.type")).isEqualTo("message");
        assertThat(JsonPath.<String>read(back, "$.conversation.id"))
                .isEqualTo(scene.c1().toString());
        assertThat(JsonPath.<String>read(back, "$.conversation.status")).isEqualTo("WAITING");
        assertThat(JsonPath.<String>read(back, "$.message.body"))
                .isEqualTo("Ana Área devolvió la conversación a la cola.");
        assertThat(JsonPath.<String>read(owner.next(), "$.conversation.status")).isEqualTo("WAITING");
    }

    @Test
    void theVisitorHearsTheStateOfTakingAndClosingButNeverASystemNote() throws Exception {
        Scene scene = scene();
        Channel visitor = subscribe(
                open("/ws/widget", WIDGET_HOST, WIDGET_ORIGIN, null, scene.c1Token()),
                Destinations.visitorConversation(scene.c1()));

        act(scene.areaCookie(), "take", scene.c1()).andExpect(status().isOk());
        String taken = visitor.next();
        assertThat(JsonPath.<String>read(taken, "$.type")).isEqualTo("conversation");
        assertThat(JsonPath.<String>read(taken, "$.status")).isEqualTo("ASSIGNED");
        assertThat(taken).doesNotContain("SYSTEM").doesNotContain("tomó");

        act(scene.areaCookie(), "close", scene.c1()).andExpect(status().isOk());
        String closed = visitor.next();
        assertThat(JsonPath.<String>read(closed, "$.type")).isEqualTo("conversation");
        assertThat(JsonPath.<String>read(closed, "$.status")).isEqualTo("CLOSED");
        assertThat(closed).doesNotContain("SYSTEM").doesNotContain("cerrada");

        assertThat(visitor.received.poll(1, TimeUnit.SECONDS))
                .as("the visitor gets no more events")
                .isNull();
    }

    // Helpers (as in StompSecurityTest)

    private Socket open(String path, String host, String origin, @Nullable Cookie cookie, @Nullable String token)
            throws Exception {
        ClientHandler handler = new ClientHandler();
        StompSession session = connectAsync(
                        path, host, origin, cookie == null ? null : cookieHeader(cookie), token, handler)
                .get(WAIT_SECONDS, TimeUnit.SECONDS);
        sockets.add(session);
        return new Socket(session);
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

    /** A subscription to a visitor topic; waits until the broker has registered it. */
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

    private static String cookieHeader(Cookie cookie) {
        return cookie.getName() + "=" + cookie.getValue();
    }

    private ResultActions act(Cookie session, String action, UUID conversation) throws Exception {
        return mvc.perform(post(CONVERSATIONS + "/" + conversation + "/" + action)
                .with(panel())
                .with(csrf())
                .cookie(session));
    }

    private Cookie login(MemberView member) throws Exception {
        MvcResult result = mvc.perform(post("/api/panel/session")
                        .with(panel())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("email", member.email(), "password", TestTeams.PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getCookie("SESSION");
    }

    private MemberView member(UUID organization, String name, Role role) {
        String email = TestTeams.uniqueEmail(role.name().toLowerCase());
        MemberView member = TenantContext.callAs(
                organization,
                () -> administration
                        .create(
                                Actor.platform(organization),
                                new NewMember(name, email, role, TestTeams.TEMPORARY_PASSWORD))
                        .member());
        users.changePassword(member.userId(), null, TestTeams.PASSWORD, null);
        return member;
    }

    private static RequestPostProcessor panel() {
        return request -> {
            request.setServerName(PANEL_HOST);
            return request;
        };
    }

    /**
     * Centro with SAC: an owner, an agent for SAC on every site, an agent for SAC on Centro only, and a visitor's
     * waiting conversation c1 on Centro.
     */
    private Scene scene() throws Exception {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, actor, company, "SAC");
        SiteView centro = fixtures.site(organization, actor, company, "Centro");
        ChannelView canal = fixtures.channel(organization, actor, centro.id(), List.of(sac));
        MemberView areaAgent = member(organization, "Ana Área", Role.AGENT);
        fixtures.grant(organization, areaAgent, sac, null);
        MemberView siteAgent = member(organization, "Sebastián Sitio", Role.AGENT);
        fixtures.grant(organization, siteAgent, sac, centro.id());
        Started c1 = widget.start(canal.publicKey(), null, new StartRequest(sac, null, null, null, "Pedido dañado"));
        return new Scene(
                login(owner),
                login(areaAgent),
                login(siteAgent),
                c1.conversation().id(),
                c1.token());
    }

    private record Scene(Cookie ownerCookie, Cookie areaCookie, Cookie siteCookie, UUID c1, String c1Token) {}

    private record Socket(StompSession session) {}

    /** Spring's client drops the Host header it is given; see StompSecurityTest. */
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

    /**
     * A session's errors are not part of these tests: a frame the server refuses shows up as an event that never
     * arrives.
     */
    private static final class ClientHandler extends StompSessionHandlerAdapter {}

    /** The messages of one subscription, in order. */
    private static final class Channel implements StompFrameHandler {

        final BlockingQueue<String> received = new LinkedBlockingQueue<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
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
