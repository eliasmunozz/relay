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
import cl.relay.members.MemberStatus;
import cl.relay.members.MemberView;
import cl.relay.members.NewMember;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelView;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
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
 * The queue actions of the panel, through real logins: take, release, close, who may be given a conversation and
 * reassign. Each change leaves a note in the history (members only); a member who may no longer see a conversation
 * gets 404 for it, and one who lost a race gets 409.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PanelQueueApiTest {

    private static final String CONVERSATIONS = "/api/panel/conversations";
    private static final String NOT_FOUND = "Esta conversación no existe o ya no la ves.";
    private static final String TAKEN = "Otro ejecutivo ya la tomó o la movió. Revisa la bandeja.";
    private static final String NOT_AN_ASSIGNEE = "Elige a alguien activo que atienda esta área en este sitio.";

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

    // Take

    @Test
    void takingAWaitingConversationAssignsItToMeAndLeavesANote() throws Exception {
        Scene scene = scene();

        act(scene.siteSession(), take(scene.c1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.assignedMemberId")
                        .value(scene.siteAgent().id().toString()))
                .andExpect(jsonPath("$.assignedMemberName").value("Sebastián Sitio"));

        assertThat(notes(scene.ownerSession(), scene.c1())).containsExactly("Sebastián Sitio tomó la conversación.");
    }

    @Test
    void aColleagueWhoTookItFirstGetsAConflictInSpanish() throws Exception {
        Scene scene = scene();
        act(scene.areaSession(), take(scene.c1())).andExpect(status().isOk());

        act(scene.siteSession(), take(scene.c1()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Ya cambió"))
                .andExpect(jsonPath("$.detail").value(TAKEN));
        act(scene.ownerSession(), take(scene.c1())).andExpect(status().isConflict());

        assertThat(assignee(scene, scene.c1())).isEqualTo(scene.areaAgent().id());
        assertThat(notes(scene.ownerSession(), scene.c1())).hasSize(1);
    }

    @Test
    void takingAConversationOfMineAgainIsANoOp() throws Exception {
        Scene scene = scene();
        act(scene.areaSession(), take(scene.c1())).andExpect(status().isOk());

        act(scene.areaSession(), take(scene.c1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
        assertThat(notes(scene.ownerSession(), scene.c1())).hasSize(1);
    }

    @Test
    void anAgentCannotTakeAConversationOutsideItsAreaOrSite() throws Exception {
        Scene scene = scene();

        act(scene.ventasSession(), take(scene.c1()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value(NOT_FOUND));
        // Its own area, but on a site it does not work on
        act(scene.siteSession(), take(scene.c3())).andExpect(status().isNotFound());
        assertThat(assignee(scene, scene.c1())).isNull();
    }

    @Test
    void anAgentCannotTakeAClosedConversation() throws Exception {
        Scene scene = scene();
        act(scene.ownerSession(), close(scene.c1())).andExpect(status().isOk());

        act(scene.siteSession(), take(scene.c1())).andExpect(status().isNotFound());
    }

    /** The preview of a SYSTEM note has no sender name: the note has no member, and it is not the contact's. */
    @Test
    void theListPreviewOfANoteIsNotAttributedToTheContact() throws Exception {
        Scene scene = scene();
        fixtures.write(
                scene.organization(),
                "UPDATE contact SET name = 'Vicky Visitante' WHERE id = (SELECT contact_id FROM conversation WHERE id = ?)",
                scene.c1());
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());

        getWith(scene.ownerSession(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(jsonPath("$.lastMessage.senderType").value("SYSTEM"))
                .andExpect(jsonPath("$.lastMessage.senderName").isEmpty());
    }

    // Release

    @Test
    void theAssigneeReleasesItBackToTheQueue() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());

        act(scene.siteSession(), release(scene.c1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.assignedMemberId").isEmpty());

        assertThat(notes(scene.ownerSession(), scene.c1()))
                .containsExactly(
                        "Sebastián Sitio tomó la conversación.", "Sebastián Sitio devolvió la conversación a la cola.");
        assertThat(openIds(scene.areaSession())).contains(scene.c1());
    }

    @Test
    void anAgentCannotReleaseAColleaguesConversation() throws Exception {
        Scene scene = scene();
        act(scene.areaSession(), take(scene.c1())).andExpect(status().isOk());

        act(scene.siteSession(), release(scene.c1())).andExpect(status().isNotFound());
        assertThat(assignee(scene, scene.c1())).isEqualTo(scene.areaAgent().id());
    }

    @Test
    void anOwnerOrAdminReleasesAnyonesConversation() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());
        act(scene.ownerSession(), release(scene.c1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING"));

        act(scene.areaSession(), take(scene.c1())).andExpect(status().isOk());
        act(scene.adminSession(), release(scene.c1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING"));
    }

    @Test
    void releasingAWaitingConversationIsNotFound() throws Exception {
        Scene scene = scene();

        act(scene.ownerSession(), release(scene.c1())).andExpect(status().isNotFound());
    }

    // Close

    @Test
    void theAssigneeClosesItAndKeepsItsAssignee() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());

        act(scene.siteSession(), close(scene.c1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.assignedMemberId")
                        .value(scene.siteAgent().id().toString()));

        assertThat(notes(scene.ownerSession(), scene.c1())).endsWith("Conversación cerrada por Sebastián Sitio.");
    }

    @Test
    void anOwnerClosesAWaitingConversationWithoutAnAssignee() throws Exception {
        Scene scene = scene();

        act(scene.ownerSession(), close(scene.c3()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.assignedMemberId").isEmpty());
    }

    @Test
    void anAgentCannotCloseAColleaguesConversation() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), close(scene.c1())).andExpect(status().isNotFound());
        act(scene.areaSession(), take(scene.c1())).andExpect(status().isOk());

        act(scene.siteSession(), close(scene.c1())).andExpect(status().isNotFound());
        getWith(scene.ownerSession(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void closingAClosedConversationAgainIsANoOp() throws Exception {
        Scene scene = scene();
        act(scene.ownerSession(), close(scene.c3())).andExpect(status().isOk());

        act(scene.ownerSession(), close(scene.c3()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        assertThat(notes(scene.ownerSession(), scene.c3())).hasSize(1);
    }

    @Test
    void aClosedConversationLeavesTheOpenListButStaysReadable() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());
        act(scene.siteSession(), close(scene.c1())).andExpect(status().isOk());

        assertThat(openIds(scene.ownerSession())).doesNotContain(scene.c1());
        assertThat(openIds(scene.areaSession())).doesNotContain(scene.c1());
        getWith(scene.ownerSession(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void aVisitorWritingAfterCloseReopensItAsWaitingWithoutAssignee() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());
        act(scene.siteSession(), close(scene.c1())).andExpect(status().isOk());

        mvc.perform(post("/api/widget/conversations/" + scene.c1() + "/messages")
                        .with(widgetHost())
                        .header("X-Visitor-Token", scene.c1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("body", "Volví, ¿alguien me ayuda?")))
                .andExpect(status().isCreated());

        getWith(scene.ownerSession(), CONVERSATIONS + "/" + scene.c1())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.assignedMemberId").isEmpty());
        assertThat(openIds(scene.areaSession())).contains(scene.c1());
    }

    // Assignees

    @Test
    void theOwnerSeesTheAdminsAndTheCoveringAgentsOfTheAreaOnTheSiteMinusTheAssignee() throws Exception {
        Scene scene = scene();

        assertThat(assignees(scene.ownerSession(), scene.c1()))
                .containsExactlyInAnyOrder(
                        scene.owner().id(),
                        scene.admin().id(),
                        scene.areaAgent().id(),
                        scene.siteAgent().id());
        assertThat(assigneeRoles(scene.ownerSession(), scene.c1()))
                .containsEntry("Ada Admin", "ADMIN")
                .containsEntry("Ana Área", "AGENT")
                .containsEntry("Olga Dueña", "OWNER");

        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());
        assertThat(assignees(scene.ownerSession(), scene.c1()))
                .containsExactlyInAnyOrder(
                        scene.owner().id(),
                        scene.admin().id(),
                        scene.areaAgent().id());
    }

    @Test
    void aSiteAgentIsOfferedOnlyTheConversationsOfItsSite() throws Exception {
        Scene scene = scene();

        assertThat(assignees(scene.ownerSession(), scene.c3()))
                .containsExactlyInAnyOrder(
                        scene.owner().id(),
                        scene.admin().id(),
                        scene.areaAgent().id());
    }

    @Test
    void disabledMembersAndAgentsOfOtherAreasAreNotOffered() throws Exception {
        Scene scene = scene();

        assertThat(assignees(scene.ownerSession(), scene.c1()))
                .doesNotContain(scene.disabled().id(), scene.ventasAgent().id());
    }

    @Test
    void theAssigneesOfAConversationIMayNotSeeAreNotFound() throws Exception {
        Scene scene = scene();

        getWith(scene.ventasSession(), CONVERSATIONS + "/" + scene.c1() + "/assignees")
                .andExpect(status().isNotFound());
    }

    // Reassign

    @Test
    void anOwnerReassignsToACoveringAgent() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());

        reassign(scene.ownerSession(), scene.c1(), scene.areaAgent().id())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.assignedMemberId")
                        .value(scene.areaAgent().id().toString()))
                .andExpect(jsonPath("$.assignedMemberName").value("Ana Área"));

        assertThat(notes(scene.ownerSession(), scene.c1())).endsWith("Olga Dueña asignó la conversación a Ana Área.");
    }

    @Test
    void anOwnerReassignsAWaitingConversationAndItIsTheTargetsNow() throws Exception {
        Scene scene = scene();

        reassign(scene.ownerSession(), scene.c3(), scene.admin().id())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(
                        jsonPath("$.assignedMemberId").value(scene.admin().id().toString()));
    }

    @Test
    void reassigningToSomeoneWhoDoesNotCoverTheAreaOrIsInactiveIsRefusedInSpanish() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());

        for (UUID target : List.of(
                scene.ventasAgent().id(),
                scene.disabled().id(),
                scene.siteAgent().id())) {
            reassign(scene.ownerSession(), scene.c1(), target)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.memberId").value(NOT_AN_ASSIGNEE));
        }
        assertThat(assignee(scene, scene.c1())).isEqualTo(scene.siteAgent().id());
    }

    @Test
    void aMissingMemberIsRefusedInSpanish() throws Exception {
        Scene scene = scene();

        postWith(scene.ownerSession(), reassignUrl(scene.c1()), json())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.memberId").value("Elige a quién asignarla."));
    }

    @Test
    void anAgentReassignsItsOwnConversation() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());

        reassign(scene.siteSession(), scene.c1(), scene.areaAgent().id()).andExpect(status().isOk());
        assertThat(assignee(scene, scene.c1())).isEqualTo(scene.areaAgent().id());
    }

    @Test
    void anAgentCannotReassignAColleaguesConversation() throws Exception {
        Scene scene = scene();
        act(scene.areaSession(), take(scene.c1())).andExpect(status().isOk());

        reassign(scene.siteSession(), scene.c1(), scene.siteAgent().id()).andExpect(status().isNotFound());
        reassign(scene.ventasSession(), scene.c1(), scene.ventasAgent().id()).andExpect(status().isNotFound());
        assertThat(assignee(scene, scene.c1())).isEqualTo(scene.areaAgent().id());
    }

    @Test
    void aClosedConversationCannotBeReassigned() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());
        act(scene.ownerSession(), close(scene.c1())).andExpect(status().isOk());

        reassign(scene.ownerSession(), scene.c1(), scene.areaAgent().id())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value(NOT_FOUND));
    }

    @Test
    void thePreviousAssigneeNoLongerSeesItAfterAReassign() throws Exception {
        Scene scene = scene();
        act(scene.siteSession(), take(scene.c1())).andExpect(status().isOk());
        reassign(scene.ownerSession(), scene.c1(), scene.areaAgent().id()).andExpect(status().isOk());

        assertThat(openIds(scene.siteSession())).doesNotContain(scene.c1());
        getWith(scene.siteSession(), CONVERSATIONS + "/" + scene.c1()).andExpect(status().isNotFound());
        getWith(scene.siteSession(), CONVERSATIONS + "/" + scene.c1() + "/messages")
                .andExpect(status().isNotFound());
        act(scene.siteSession(), close(scene.c1())).andExpect(status().isNotFound());
        assertThat(openIds(scene.areaSession())).contains(scene.c1());
    }

    @Test
    void theQueueActionsNeedASessionAndTheCsrfToken() throws Exception {
        Scene scene = scene();

        mvc.perform(post(take(scene.c1())).with(panel()).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(take(scene.c1())).with(panel()).cookie(scene.siteSession()))
                .andExpect(status().isForbidden());
        mvc.perform(post(close(scene.c1())).with(panel()).cookie(scene.ownerSession()))
                .andExpect(status().isForbidden());
        assertThat(assignee(scene, scene.c1())).isNull();
    }

    @Test
    void membersOfAnotherOrganizationCannotActOnTheQueue() throws Exception {
        Scene scene = scene();
        Cookie outsider = login(member(fixtures.organization(), "Otra Dueña", Role.OWNER));

        act(outsider, take(scene.c1())).andExpect(status().isNotFound());
        act(outsider, release(scene.c1())).andExpect(status().isNotFound());
        act(outsider, close(scene.c1())).andExpect(status().isNotFound());
        getWith(outsider, CONVERSATIONS + "/" + scene.c1() + "/assignees").andExpect(status().isNotFound());
        reassign(outsider, scene.c1(), scene.areaAgent().id()).andExpect(status().isNotFound());
        assertThat(assignee(scene, scene.c1())).isNull();
        assertThat(notes(scene.ownerSession(), scene.c1())).isEmpty();
    }

    // Helpers

    private String take(UUID conversation) {
        return CONVERSATIONS + "/" + conversation + "/take";
    }

    private String release(UUID conversation) {
        return CONVERSATIONS + "/" + conversation + "/release";
    }

    private String close(UUID conversation) {
        return CONVERSATIONS + "/" + conversation + "/close";
    }

    private String reassignUrl(UUID conversation) {
        return CONVERSATIONS + "/" + conversation + "/reassign";
    }

    /** Pages of a queue action take no body. */
    private ResultActions act(Cookie session, String url) throws Exception {
        return mvc.perform(post(url).with(panel()).with(csrf()).cookie(session));
    }

    private ResultActions reassign(Cookie session, UUID conversation, UUID member) throws Exception {
        return postWith(session, reassignUrl(conversation), json("memberId", member.toString()));
    }

    private List<String> notes(Cookie session, UUID conversation) throws Exception {
        String messages = getWith(session, CONVERSATIONS + "/" + conversation + "/messages")
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(messages, "$[?(@.senderType == 'SYSTEM')].body");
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

    private Set<UUID> assignees(Cookie session, UUID conversation) throws Exception {
        List<String> ids = JsonPath.read(assigneesJson(session, conversation), "$[*].memberId");
        return ids.stream().map(UUID::fromString).collect(Collectors.toSet());
    }

    /** Name to role, for the assignees of a conversation. */
    private Map<String, String> assigneeRoles(Cookie session, UUID conversation) throws Exception {
        List<Map<String, String>> rows = JsonPath.read(assigneesJson(session, conversation), "$");
        return rows.stream().collect(Collectors.toMap(row -> row.get("name"), row -> row.get("role")));
    }

    private String assigneesJson(Cookie session, UUID conversation) throws Exception {
        return getWith(session, CONVERSATIONS + "/" + conversation + "/assignees")
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    /** The member who holds the conversation (null when none), read from the database as the organization. */
    private UUID assignee(Scene scene, UUID conversation) {
        return TenantContext.callAs(
                scene.organization(),
                () -> jdbc.sql("SELECT assigned_member_id FROM conversation WHERE id = ?")
                        .param(conversation)
                        .query((rs, row) -> rs.getObject("assigned_member_id", UUID.class))
                        .list()
                        .getFirst());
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
     * Centro (SAC and Ventas) and Norte (SAC), three waiting conversations: c1 and c2 on Centro, c3 on Norte. Members:
     * an owner, an admin, an agent for SAC on every site, an agent for SAC on Centro only, an agent for Ventas, and a
     * disabled agent for SAC.
     */
    private Scene scene() throws Exception {
        UUID organization = fixtures.organization();
        MemberView owner = member(organization, "Olga Dueña", Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, actor, company, "SAC");
        UUID ventas = fixtures.team(organization, actor, company, "Ventas");
        SiteView centro = fixtures.site(organization, actor, company, "Centro");
        SiteView norte = fixtures.site(organization, actor, company, "Norte");
        ChannelView canalCentro = fixtures.channel(organization, actor, centro.id(), List.of(sac, ventas));
        ChannelView canalNorte = fixtures.channel(organization, actor, norte.id(), List.of(sac));

        MemberView admin = member(organization, "Ada Admin", Role.ADMIN);
        MemberView areaAgent = member(organization, "Ana Área", Role.AGENT);
        fixtures.grant(organization, areaAgent, sac, null);
        MemberView siteAgent = member(organization, "Sebastián Sitio", Role.AGENT);
        fixtures.grant(organization, siteAgent, sac, centro.id());
        MemberView ventasAgent = member(organization, "Vicente Ventas", Role.AGENT);
        fixtures.grant(organization, ventasAgent, ventas, null);
        MemberView disabled = member(organization, "Diego Desactivado", Role.AGENT);
        fixtures.grant(organization, disabled, sac, null);
        TenantContext.runAs(
                organization,
                () -> administration.changeStatus(Actor.platform(organization), disabled.id(), MemberStatus.DISABLED));

        Started c1 =
                widget.start(canalCentro.publicKey(), null, new StartRequest(sac, null, null, null, "Pedido dañado"));
        Started c2 = widget.start(canalCentro.publicKey(), null, new StartRequest(ventas, null, null, null, "Precio"));
        Started c3 = widget.start(canalNorte.publicKey(), null, new StartRequest(sac, null, null, null, "Cambio"));

        return new Scene(
                organization,
                owner,
                admin,
                areaAgent,
                siteAgent,
                ventasAgent,
                disabled,
                login(owner),
                login(admin),
                login(areaAgent),
                login(siteAgent),
                login(ventasAgent),
                c1.conversation().id(),
                c2.conversation().id(),
                c3.conversation().id(),
                c1.token());
    }

    private record Scene(
            UUID organization,
            MemberView owner,
            MemberView admin,
            MemberView areaAgent,
            MemberView siteAgent,
            MemberView ventasAgent,
            MemberView disabled,
            Cookie ownerSession,
            Cookie adminSession,
            Cookie areaSession,
            Cookie siteSession,
            Cookie ventasSession,
            UUID c1,
            UUID c2,
            UUID c3,
            String c1Token) {}
}
