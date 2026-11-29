package cl.relay.panel.internal;

import static cl.relay.support.ConversationFixtures.PANEL_HOST;
import static cl.relay.support.ConversationFixtures.WIDGET_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.conversations.WidgetConversations;
import cl.relay.conversations.WidgetConversations.StartRequest;
import cl.relay.conversations.WidgetConversations.Started;
import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelView;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.TestTeams;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
 * The inbox of the panel, through real logins: what each member sees and may answer, how a reply takes a waiting
 * conversation, and read pointers.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PanelConversationApiTest {

    private static final String CONVERSATIONS = "/api/panel/conversations";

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

    private ConversationFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
    }

    @Test
    void ownerSeesEveryOpenConversation() throws Exception {
        Scene scene = scene();

        assertThat(openIds(scene.owner())).containsExactlyInAnyOrder(scene.c1(), scene.c2(), scene.c3());
    }

    @Test
    void anAgentSeesTheWaitingConversationsOfItsAreaOnEverySiteAndNoOtherArea() throws Exception {
        Scene scene = scene();

        assertThat(openIds(scene.areaAgent())).containsExactlyInAnyOrder(scene.c1(), scene.c3());
        assertThat(openIds(scene.ventasAgent())).containsExactly(scene.c2());
    }

    @Test
    void anAgentWithOneSiteSeesOnlyThatSite() throws Exception {
        Scene scene = scene();

        assertThat(openIds(scene.siteAgent())).containsExactly(scene.c1());
    }

    @Test
    void replyingToAWaitingConversationTakesItAndOnlyItsAssigneeSeesItAfterwards() throws Exception {
        Scene scene = scene();

        reply(scene.siteAgent(), scene.c1(), "Te ayudo con el pedido.")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderType").value("MEMBER"))
                .andExpect(jsonPath("$.senderMemberId")
                        .value(scene.siteMember().id().toString()))
                .andExpect(jsonPath("$.body").value("Te ayudo con el pedido."));

        getWith(scene.siteAgent(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.assignedMemberId")
                        .value(scene.siteMember().id().toString()));
        getWith(scene.owner(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));

        // Taken: the area's other agent loses it from the list and from every endpoint
        assertThat(openIds(scene.areaAgent())).containsExactly(scene.c3());
        getWith(scene.areaAgent(), CONVERSATIONS + "/" + scene.c1()).andExpect(status().isNotFound());
        getWith(scene.areaAgent(), CONVERSATIONS + "/" + scene.c1() + "/messages")
                .andExpect(status().isNotFound());
        reply(scene.areaAgent(), scene.c1(), "Yo lo tomo").andExpect(status().isNotFound());
        read(scene.areaAgent(), scene.c1(), scene.firstOfC1()).andExpect(status().isNotFound());
    }

    @Test
    void anAgentCannotAnswerAnotherAgentsConversationButAnOwnerCan() throws Exception {
        Scene scene = scene();
        reply(scene.owner(), scene.c3(), "Lo veo yo").andExpect(status().isCreated());

        // Assigned to the owner: the area's agent cannot see it, so cannot answer it
        getWith(scene.areaAgent(), CONVERSATIONS + "/" + scene.c3())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Esta conversación no existe o ya no la ves."));
        reply(scene.areaAgent(), scene.c3(), "Intrusa").andExpect(status().isNotFound());

        // Assigned to the site agent: an owner answers it and it stays with that agent
        reply(scene.siteAgent(), scene.c1(), "Mío").andExpect(status().isCreated());
        reply(scene.owner(), scene.c1(), "Supervisando")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderType").value("MEMBER"));
        getWith(scene.owner(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(jsonPath("$.assignedMemberId")
                        .value(scene.siteMember().id().toString()));
    }

    @Test
    void repliesAreValidatedInSpanish() throws Exception {
        Scene scene = scene();

        for (String body : new String[] {null, "   "}) {
            postWith(scene.owner(), CONVERSATIONS + "/" + scene.c1() + "/messages", json("body", body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.body").value("Escribe un mensaje."));
        }
        postWith(scene.owner(), CONVERSATIONS + "/" + scene.c1() + "/messages", json("body", "a".repeat(4001)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.body").value("Usa como máximo 4000 caracteres."));
        // Nothing was written by the refused replies
        assertThat(messageCount(scene, scene.c1())).isEqualTo(1L);
    }

    @Test
    void readingMarksTheMessagesAsSeenAndTheUnreadCountFollows() throws Exception {
        Scene scene = scene();
        visitorWrites(scene, "Sigo esperando");
        visitorWrites(scene, "¿Alguien me responde?");

        getWith(scene.owner(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(jsonPath("$.unread").value(3));

        String last = JsonPath.read(
                getWith(scene.owner(), CONVERSATIONS + "/" + scene.c1() + "/messages")
                        .andExpect(jsonPath("$.length()").value(3))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$[2].id");
        read(scene.owner(), scene.c1(), last).andExpect(status().isNoContent());

        getWith(scene.owner(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(jsonPath("$.unread").value(0));
        getWith(scene.owner(), CONVERSATIONS + "/" + scene.c1() + "/messages?after=" + last)
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void closedConversationsLeaveTheOpenListButStayReadable() throws Exception {
        Scene scene = scene();
        fixtures.write(
                scene.organization(),
                "UPDATE conversation SET status = 'CLOSED', assigned_member_id = ?, closed_at = now() WHERE id = ?",
                scene.ownerMemberId(),
                scene.c2());

        assertThat(openIds(scene.owner())).doesNotContain(scene.c2());
        getWith(scene.owner(), CONVERSATIONS + "/" + scene.c2())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void membersOfAnotherOrganizationSeeNothingOfThisOne() throws Exception {
        Scene scene = scene();
        Cookie outsider = ownerSession(fixtures.organization());

        assertThat(openIds(outsider)).isEmpty();
        getWith(outsider, CONVERSATIONS + "/" + scene.c1())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Esta conversación no existe o ya no la ves."));
        getWith(outsider, CONVERSATIONS + "/" + scene.c1() + "/messages").andExpect(status().isNotFound());
        reply(outsider, scene.c1(), "Intrusa").andExpect(status().isNotFound());
        read(outsider, scene.c1(), scene.firstOfC1()).andExpect(status().isNotFound());
        assertThat(messageCount(scene, scene.c1())).isEqualTo(1L);
    }

    @Test
    void theInboxNeedsASessionAndTheCsrfTokenToAnswer() throws Exception {
        Scene scene = scene();

        mvc.perform(get(CONVERSATIONS).with(panel())).andExpect(status().isUnauthorized());
        mvc.perform(post(CONVERSATIONS + "/" + scene.c1() + "/messages")
                        .with(panel())
                        .cookie(scene.owner())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("body", "Sin token")))
                .andExpect(status().isForbidden());
        assertThat(messageCount(scene, scene.c1())).isEqualTo(1L);
    }

    /** A visitor writes through the widget API (its own token), as a real visitor would. */
    private void visitorWrites(Scene scene, String body) throws Exception {
        mvc.perform(post("/api/widget/conversations/" + scene.c1() + "/messages")
                        .with(widgetHost())
                        .header("X-Visitor-Token", scene.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("body", body)))
                .andExpect(status().isCreated());
    }

    private Set<UUID> openIds(Cookie session) throws Exception {
        List<String> ids = JsonPath.read(
                getWith(session, CONVERSATIONS)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$[*].id");
        return ids.stream().map(UUID::fromString).collect(Collectors.toSet());
    }

    private long messageCount(Scene scene, UUID conversation) {
        return fixtures.read(
                scene.organization(),
                "SELECT count(*) FROM message WHERE conversation_id = ?",
                Long.class,
                conversation);
    }

    private ResultActions reply(Cookie session, UUID conversation, String body) throws Exception {
        return postWith(session, CONVERSATIONS + "/" + conversation + "/messages", json("body", body));
    }

    private ResultActions read(Cookie session, UUID conversation, String message) throws Exception {
        return postWith(session, CONVERSATIONS + "/" + conversation + "/read", json("messageId", message));
    }

    /** The owner's session, for an organization of its own (outsider tests). */
    private Cookie ownerSession(UUID organization) throws Exception {
        MemberView owner = fixtures.member(organization, Role.OWNER);
        return login(owner.email());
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

    private ResultActions getWith(Cookie session, String url) throws Exception {
        return mvc.perform(get(url).with(panel()).cookie(session));
    }

    private ResultActions postWith(Cookie session, String url, String body) throws Exception {
        return mvc.perform(post(url)
                .with(panel())
                .with(csrf())
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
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
     * An organization with two sites (Centro, Norte), two areas (SAC, Ventas), a channel on Centro offering both areas
     * and one on Norte offering SAC, three visitors' conversations, and four members with different access.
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
        Started c2 = widget.start(canalCentro.publicKey(), null, new StartRequest(ventas, null, null, null, "Precio"));
        Started c3 = widget.start(canalNorte.publicKey(), null, new StartRequest(sac, null, null, null, "Cambio"));

        return new Scene(
                organization,
                ownerMember.id(),
                login(ownerMember.email()),
                login(areaAgent.email()),
                login(siteAgent.email()),
                login(ventasAgent.email()),
                siteAgent,
                sac,
                ventas,
                centro.id(),
                norte.id(),
                c1.conversation().id(),
                c2.conversation().id(),
                c3.conversation().id(),
                c1.token(),
                c1.messages().get(0).id().toString());
    }

    private record Scene(
            UUID organization,
            UUID ownerMemberId,
            Cookie owner,
            Cookie areaAgent,
            Cookie siteAgent,
            Cookie ventasAgent,
            MemberView siteMember,
            UUID sac,
            UUID ventas,
            UUID centro,
            UUID norte,
            UUID c1,
            UUID c2,
            UUID c3,
            String token,
            String firstOfC1) {}
}
