package cl.relay.conversations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.conversations.AssistantConversations.Pending;
import cl.relay.conversations.AssistantConversations.Turn;
import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Membership;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import cl.relay.members.TeamScope;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.FakeAssistantGate;
import cl.relay.support.TestAssistantExecutor;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The AI assistant's side of a conversation in status AI, through the services the assistant module uses: what it
 * reads, what it posts, when it hands over, and what each side (visitor, members) sees of it.
 */
@SpringBootTest
class AssistantConversationsTest {

    private static final String ASSISTANT = "Lía";
    private static final String NOTE_PREFIX = "La IA derivó la conversación. Motivo: ";

    @Autowired
    private AssistantConversations assistant;

    @Autowired
    private WidgetConversations widget;

    @Autowired
    private ConversationActions actions;

    @Autowired
    private Inbox inbox;

    @Autowired
    private VisitorTokens tokens;

    @Autowired
    private FakeAssistantGate gate;

    /** Held: these tests play the assistant's part themselves. */
    @Autowired
    private TestAssistantExecutor assistantExecutor;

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
        gate.reset();
        assistantExecutor.hold();
    }

    @AfterEach
    void tearDown() {
        gate.reset();
        assistantExecutor.release();
    }

    @Test
    void aNewConversationGoesToTheAssistantWhenItAttendsAndToPeopleWhenItDoesNot() {
        Scene scene = scene();

        gate.attendWith(ASSISTANT);
        UUID attended = start(scene, "Hola").conversation().id();
        assertThat(statusOf(scene, attended)).isEqualTo("AI");

        gate.reset();
        WidgetConversations.Started waiting = start(scene, "Hola otra vez");
        assertThat(waiting.conversation().status()).isEqualTo(ConversationStatus.WAITING);
        assertThat(statusOf(scene, waiting.conversation().id())).isEqualTo("WAITING");
    }

    @Test
    void pendingDescribesTheVisitorsNewestMessageAndTheTranscript() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();
        UUID first = started.messages().getFirst().id();

        Pending before = pending(scene, conversation);
        assertThat(before.conversationId()).isEqualTo(conversation);
        assertThat(before.siteId()).isEqualTo(scene.site());
        assertThat(before.teamId()).isEqualTo(scene.team());
        assertThat(before.lastContactMessageId()).isEqualTo(first);
        assertThat(before.aiReplies()).isZero();
        assertThat(before.transcript()).containsExactly(new Turn(SenderType.CONTACT, "Hola"));

        assertThat(reply(scene, conversation, first, "¿En qué te ayudo?")).isTrue();
        assertThat(pending(scene, conversation)).as("the assistant spoke last").isNull();

        UUID question = widget.post(visitorOf(started), conversation, "¿Cuánto demora el envío?")
                .id();
        Pending after = pending(scene, conversation);
        assertThat(after.lastContactMessageId()).isEqualTo(question);
        assertThat(after.aiReplies()).isEqualTo(1);
        assertThat(after.transcript())
                .containsExactly(
                        new Turn(SenderType.CONTACT, "Hola"),
                        new Turn(SenderType.AI, "¿En qué te ayudo?"),
                        new Turn(SenderType.CONTACT, "¿Cuánto demora el envío?"));
    }

    @Test
    void theTranscriptHoldsTheLatestThirtyTurnsOldestFirst() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "m0");
        UUID conversation = started.conversation().id();
        for (int i = 1; i <= 34; i++) {
            widget.post(visitorOf(started), conversation, "m" + i);
        }

        Pending pending = pending(scene, conversation);
        assertThat(pending.transcript()).hasSize(30);
        assertThat(pending.transcript().getFirst().body()).isEqualTo("m5");
        assertThat(pending.transcript().getLast().body()).isEqualTo("m34");
        assertThat(statusOf(scene, conversation))
                .as("writing does not end the AI")
                .isEqualTo("AI");
    }

    @Test
    void aReplyIsPostedWithTheAssistantsNameForTheVisitorAndForMembers() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();

        assertThat(reply(scene, conversation, started.messages().getFirst().id(), "¿En qué te ayudo?"))
                .isTrue();

        VisitorMessageView forVisitor =
                widget.messages(visitorOf(started), conversation, null).getLast();
        assertThat(forVisitor.senderType()).isEqualTo(SenderType.AI);
        assertThat(forVisitor.senderName()).isEqualTo(ASSISTANT);
        assertThat(forVisitor.body()).isEqualTo("¿En qué te ayudo?");

        MessageView forMembers = membersMessages(scene, conversation).getLast();
        assertThat(forMembers.senderType()).isEqualTo(SenderType.AI);
        assertThat(forMembers.senderName()).isEqualTo(ASSISTANT);

        ConversationView listed = open(scene, scene.agentMembership(), scene.agentScope(), conversation);
        assertThat(listed.status()).isEqualTo(ConversationStatus.AI);
        assertThat(listed.lastMessage().senderName()).isEqualTo(ASSISTANT);
    }

    @Test
    void aReplyIsSkippedWhenTheVisitorWroteAgainAndTheNewerMessageGetsItsOwn() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();
        UUID first = started.messages().getFirst().id();
        UUID second =
                widget.post(visitorOf(started), conversation, "¿Siguen ahí?").id();

        assertThat(reply(scene, conversation, first, "Respuesta a lo anterior")).isFalse();
        assertThat(aiMessages(scene, conversation)).isZero();
        assertThat(pending(scene, conversation).lastContactMessageId()).isEqualTo(second);
    }

    @Test
    void aReplyIsSkippedAfterAMemberTookTheConversation() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();

        take(scene, scene.agentMembership(), conversation);

        assertThat(reply(scene, conversation, started.messages().getFirst().id(), "Hola"))
                .isFalse();
        assertThat(aiMessages(scene, conversation)).isZero();
        assertThat(statusOf(scene, conversation)).isEqualTo("ASSIGNED");
        assertThat(pending(scene, conversation)).isNull();
    }

    @Test
    void aHandOffGoesBackToTheQueueWithAFarewellAndANoteForMembers() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();

        assertThat(assistant.handOff(
                        scene.organization(),
                        conversation,
                        "No sé el precio.",
                        "Pregunta por el precio de la silla.",
                        "Te paso con una persona.",
                        ASSISTANT))
                .isTrue();

        assertThat(statusOf(scene, conversation)).isEqualTo("WAITING");
        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT count(*) FROM conversation WHERE id = ? AND assigned_member_id IS NULL",
                        Long.class,
                        conversation))
                .isEqualTo(1L);

        List<VisitorMessageView> forVisitor = widget.messages(visitorOf(started), conversation, null);
        assertThat(forVisitor).extracting(VisitorMessageView::senderType).doesNotContain(SenderType.SYSTEM);
        VisitorMessageView farewell = forVisitor.getLast();
        assertThat(farewell.senderType()).isEqualTo(SenderType.AI);
        assertThat(farewell.senderName()).isEqualTo(ASSISTANT);
        assertThat(farewell.body()).isEqualTo("Te paso con una persona.");

        assertThat(notes(scene, conversation))
                .containsExactly(NOTE_PREFIX + "No sé el precio. Resumen: Pregunta por el precio de la silla.");
        assertThat(membersMessages(scene, conversation).getLast().senderType()).isEqualTo(SenderType.SYSTEM);

        assertThat(assistant.handOff(scene.organization(), conversation, "Otra vez", null, null, ASSISTANT))
                .as("only from status AI")
                .isFalse();
        assertThat(notes(scene, conversation)).hasSize(1);
    }

    @Test
    void aHandOffIsANoOpWhenTheAssistantDoesNotHoldTheConversation() {
        Scene scene = scene();
        UUID conversation = start(scene, "Hola").conversation().id();

        assertThat(assistant.handOff(scene.organization(), conversation, "Motivo", null, "Adiós", ASSISTANT))
                .isFalse();

        assertThat(statusOf(scene, conversation)).isEqualTo("WAITING");
        assertThat(notes(scene, conversation)).isEmpty();
        assertThat(membersMessages(scene, conversation)).hasSize(1);
    }

    @Test
    void takingAConversationFromTheAssistantAssignsItAndLeavesANote() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        UUID conversation = start(scene, "Hola").conversation().id();

        take(scene, scene.agentMembership(), conversation);

        assertThat(statusOf(scene, conversation)).isEqualTo("ASSIGNED");
        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT count(*) FROM conversation WHERE id = ? AND assigned_member_id = ?",
                        Long.class,
                        conversation,
                        scene.agent().id()))
                .isEqualTo(1L);
        assertThat(notes(scene, conversation)).hasSize(1);
        assertThat(notes(scene, conversation).getFirst()).contains("tomó la conversación");
    }

    @Test
    void anAgentOfTheAreaSeesTheConversationsTheAssistantAttends() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        UUID conversation = start(scene, "Hola").conversation().id();

        assertThat(openIds(scene, scene.agentMembership(), scene.agentScope())).contains(conversation);
        TeamScope otherArea = new TeamScope(false, List.of(new TeamAccessEntry(UUID.randomUUID(), null)));
        assertThat(openIds(scene, scene.agentMembership(), otherArea)).doesNotContain(conversation);
    }

    @Test
    void theVisitorSeesTheAssistantsMessagesAsUnreadButNeverTheNotes() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();
        VisitorSession visitor = visitorOf(started);
        reply(scene, conversation, started.messages().getFirst().id(), "¿En qué te ayudo?");
        take(scene, scene.agentMembership(), conversation);

        List<VisitorConversationView> listed = widget.conversations(visitor);
        assertThat(listed.getFirst().unread()).isEqualTo(1);
        assertThat(listed.getFirst().status()).isEqualTo(ConversationStatus.ASSIGNED);
        assertThat(widget.messages(visitor, conversation, null))
                .extracting(VisitorMessageView::senderType)
                .containsExactly(SenderType.CONTACT, SenderType.AI);
    }

    @Test
    void aVisitorCanAskForAPersonOnlyInTheirOwnAssistantConversation() {
        Scene scene = scene();
        gate.attendWith(ASSISTANT);
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();
        WidgetConversations.Started other = start(scene, "Soy otra persona");

        assertThatThrownBy(() -> widget.requestPerson(visitorOf(other), conversation))
                .isInstanceOf(ConversationNotFoundException.class);
        assertThat(statusOf(scene, conversation))
                .as("another visitor changes nothing")
                .isEqualTo("AI");

        widget.requestPerson(visitorOf(started), conversation);
        assertThat(statusOf(scene, conversation)).isEqualTo("WAITING");
        assertThat(notes(scene, conversation)).hasSize(1);
        assertThat(notes(scene, conversation).getFirst()).endsWith("El cliente pidió hablar con una persona.");

        widget.requestPerson(visitorOf(started), conversation);
        assertThat(notes(scene, conversation)).hasSize(1);
        assertThat(statusOf(scene, conversation)).isEqualTo("WAITING");
    }

    @Test
    void aClosedConversationReturnsToTheAssistantWhenItAttendsTheAreaAgain() {
        Scene scene = scene();
        WidgetConversations.Started started = start(scene, "Hola");
        UUID conversation = started.conversation().id();
        TenantContext.callAs(
                scene.organization(), () -> actions.close(scene.ownerMembership(), scene.ownerScope(), conversation));
        assertThat(statusOf(scene, conversation)).isEqualTo("CLOSED");

        gate.attendWith(ASSISTANT);
        widget.post(visitorOf(started), conversation, "¿Siguen ahí?");

        assertThat(statusOf(scene, conversation)).isEqualTo("AI");
        assertThat(fixtures.read(scene.organization(), """
                        SELECT count(*) FROM conversation
                        WHERE id = ? AND assigned_member_id IS NULL AND closed_at IS NULL
                        """, Long.class, conversation))
                .isEqualTo(1L);
    }

    /** A channel with one area (SAC) on one site, an owner, and an agent who covers the area on every site. */
    private Scene scene() {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, actor, company, "SAC");
        UUID site = fixtures.site(organization, actor, company, "Centro").id();
        ChannelView channel = fixtures.channel(organization, actor, site, List.of(sac));
        MemberView agent = fixtures.member(organization, Role.AGENT);
        fixtures.grant(organization, agent, sac, null);
        return new Scene(organization, owner, agent, sac, site, channel.publicKey());
    }

    private WidgetConversations.Started start(Scene scene, String message) {
        return widget.start(
                scene.key(), null, new WidgetConversations.StartRequest(scene.team(), null, null, null, message));
    }

    private VisitorSession visitorOf(WidgetConversations.Started started) {
        return tokens.authenticate(started.token()).orElseThrow();
    }

    private Pending pending(Scene scene, UUID conversation) {
        return assistant.pending(scene.organization(), conversation);
    }

    private boolean reply(Scene scene, UUID conversation, UUID answering, String text) {
        return assistant.reply(scene.organization(), conversation, answering, ASSISTANT, text);
    }

    private void take(Scene scene, Membership member, UUID conversation) {
        TenantContext.callAs(scene.organization(), () -> actions.take(member, scene.agentScope(), conversation));
    }

    private ConversationView open(Scene scene, Membership member, TeamScope scope, UUID conversation) {
        return TenantContext.callAs(
                scene.organization(),
                () -> inbox.open(member, scope).stream()
                        .filter(view -> view.id().equals(conversation))
                        .findFirst()
                        .orElseThrow());
    }

    private List<MessageView> membersMessages(Scene scene, UUID conversation) {
        return TenantContext.callAs(
                scene.organization(),
                () -> inbox.messages(scene.ownerMembership(), scene.ownerScope(), conversation, null));
    }

    private String statusOf(Scene scene, UUID conversation) {
        return fixtures.read(
                scene.organization(), "SELECT status FROM conversation WHERE id = ?", String.class, conversation);
    }

    private long aiMessages(Scene scene, UUID conversation) {
        return fixtures.read(
                scene.organization(),
                "SELECT count(*) FROM message WHERE conversation_id = ? AND sender_type = 'AI'",
                Long.class,
                conversation);
    }

    /** The system notes of the conversation, oldest first (members' history only). */
    private List<String> notes(Scene scene, UUID conversation) {
        return TenantContext.callAs(
                scene.organization(),
                () -> jdbc.sql("""
                                SELECT body FROM message
                                WHERE conversation_id = ? AND sender_type = 'SYSTEM' ORDER BY id
                                """).param(conversation).query(String.class).list());
    }

    private List<UUID> openIds(Scene scene, Membership member, TeamScope scope) {
        return TenantContext.callAs(
                scene.organization(),
                () -> inbox.open(member, scope).stream()
                        .map(ConversationView::id)
                        .toList());
    }

    private record Scene(UUID organization, MemberView owner, MemberView agent, UUID team, UUID site, String key) {

        Membership ownerMembership() {
            return new Membership(organization, "Org", owner.id(), Role.OWNER);
        }

        Membership agentMembership() {
            return new Membership(organization, "Org", agent.id(), Role.AGENT);
        }

        TeamScope ownerScope() {
            return new TeamScope(true, List.of());
        }

        TeamScope agentScope() {
            return new TeamScope(false, List.of(new TeamAccessEntry(team, null)));
        }
    }
}
