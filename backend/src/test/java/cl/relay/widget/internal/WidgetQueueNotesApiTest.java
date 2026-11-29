package cl.relay.widget.internal;

import static cl.relay.support.ConversationFixtures.WIDGET_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.conversations.ConversationActions;
import cl.relay.conversations.WidgetConversations;
import cl.relay.conversations.WidgetConversations.StartRequest;
import cl.relay.conversations.WidgetConversations.Started;
import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Membership;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import cl.relay.members.TeamScope;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelView;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The queue's system notes ("X tomó la conversación") are for members only: the visitor's message list never shows
 * them, however many actions leave them, while the members' history does.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WidgetQueueNotesApiTest {

    private static final String TOKEN = "X-Visitor-Token";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ConversationActions actions;

    @Autowired
    private WidgetConversations widget;

    @Autowired
    private OrganizationService organizations;

    @Autowired
    private MemberAdministration administration;

    @Autowired
    private UserAccounts users;

    @Autowired
    private StructureAdministration structure;

    @Autowired
    private JdbcClient jdbc;

    private ConversationFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
    }

    @Test
    void theVisitorNeverSeesTheSystemNotesOfTakingReleasingOrClosing() throws Exception {
        Scene scene = scene();
        visitorMessages(scene.visitor(), scene.conversation()).andExpect(status().isOk());
        assertThat(bodiesSeenBy(scene)).containsExactly("Hola, necesito ayuda");

        Membership agent = scene.agent();
        TeamScope agentScope = new TeamScope(false, List.of(new TeamAccessEntry(scene.sac(), null)));
        TenantContext.runAs(scene.organization(), () -> actions.take(agent, agentScope, scene.conversation()));
        TenantContext.runAs(scene.organization(), () -> actions.release(agent, agentScope, scene.conversation()));
        TenantContext.runAs(scene.organization(), () -> actions.take(agent, agentScope, scene.conversation()));
        TenantContext.runAs(scene.organization(), () -> actions.close(agent, agentScope, scene.conversation()));

        // The members' history has all of them
        assertThat(systemNotes(scene)).hasSize(4);
        // The visitor's list has only what the visitor and the members wrote to them
        assertThat(bodiesSeenBy(scene)).containsExactly("Hola, necesito ayuda");
        assertThat(visitorSenderTypes(scene)).containsOnly("CONTACT");
    }

    @Test
    void theVisitorSeesTheMembersRepliesButNoNoteAroundThem() throws Exception {
        Scene scene = scene();
        Membership agent = scene.agent();
        TeamScope agentScope = new TeamScope(false, List.of(new TeamAccessEntry(scene.sac(), null)));
        TenantContext.runAs(scene.organization(), () -> actions.take(agent, agentScope, scene.conversation()));
        TenantContext.runAs(
                scene.organization(),
                () -> actions.close(scene.owner(), new TeamScope(true, List.of()), scene.conversation()));

        assertThat(bodiesSeenBy(scene)).containsExactly("Hola, necesito ayuda");
        assertThat(systemNotes(scene)).hasSize(2);
    }

    /**
     * The visitor catches up from the last message they have. Notes are filtered after the page is read, so a page of
     * nothing but notes must not end the catch-up: the visitor still gets what was written after them.
     */
    @Test
    void aLongRunOfNotesDoesNotHideWhatTheVisitorIsWaitingFor() throws Exception {
        Scene scene = scene();
        String first = JsonPath.read(
                visitorMessages(scene.visitor(), scene.conversation())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$[0].id");
        Membership owner = scene.owner();
        TeamScope everything = new TeamScope(true, List.of());
        for (int i = 0; i < 100; i++) {
            TenantContext.runAs(scene.organization(), () -> actions.take(owner, everything, scene.conversation()));
            TenantContext.runAs(scene.organization(), () -> actions.release(owner, everything, scene.conversation()));
        }
        TenantContext.runAs(scene.organization(), () -> actions.take(owner, everything, scene.conversation()));
        assertThat(systemNotes(scene)).hasSize(201);
        mvc.perform(post("/api/widget/conversations/" + scene.conversation() + "/messages")
                        .with(widgetHost())
                        .header(TOKEN, scene.visitor())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("body", "¿Sigue alguien ahí?")))
                .andExpect(status().isCreated());

        String json = mvc.perform(get("/api/widget/conversations/" + scene.conversation() + "/messages")
                        .with(widgetHost())
                        .header(TOKEN, scene.visitor())
                        .param("after", first))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(json, "$[*].body")).containsExactly("¿Sigue alguien ahí?");
    }

    private List<String> bodiesSeenBy(Scene scene) throws Exception {
        String json = visitorMessages(scene.visitor(), scene.conversation())
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$[*].body");
    }

    private List<String> visitorSenderTypes(Scene scene) throws Exception {
        String json = visitorMessages(scene.visitor(), scene.conversation())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$[*].senderType");
    }

    private List<String> systemNotes(Scene scene) {
        return TenantContext.callAs(
                scene.organization(),
                () -> jdbc.sql(
                                "SELECT body FROM message WHERE conversation_id = ? AND sender_type = 'SYSTEM' ORDER BY id")
                        .param(scene.conversation())
                        .query(String.class)
                        .list());
    }

    private ResultActions visitorMessages(String token, UUID conversation) throws Exception {
        return mvc.perform(get("/api/widget/conversations/" + conversation + "/messages")
                .with(widgetHost())
                .header(TOKEN, token));
    }

    private static RequestPostProcessor widgetHost() {
        return request -> {
            request.setServerName(WIDGET_HOST);
            return request;
        };
    }

    private Scene scene() throws Exception {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, actor, company, "SAC");
        SiteView centro = fixtures.site(organization, actor, company, "Centro");
        ChannelView channel = fixtures.channel(organization, actor, centro.id(), List.of(sac));
        MemberView agent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, agent, sac, null);
        Started started = widget.start(
                channel.publicKey(), null, new StartRequest(sac, null, null, null, "Hola, necesito ayuda"));
        return new Scene(
                organization,
                new Membership(organization, "Org", owner.id(), Role.OWNER),
                new Membership(organization, "Org", agent.id(), Role.AGENT),
                sac,
                started.conversation().id(),
                started.token());
    }

    private record Scene(
            UUID organization, Membership owner, Membership agent, UUID sac, UUID conversation, String visitor) {}
}
