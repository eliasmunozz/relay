package cl.relay.widget.internal;

import static cl.relay.support.ConversationFixtures.WIDGET_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelView;
import cl.relay.structure.FieldMode;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.FakeAssistantGate;
import cl.relay.support.TestAssistantExecutor;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The visitor API on the widget host, through MockMvc: channel settings, starting conversations (validation, tokens,
 * contacts shared by email), and what each visitor may read or write.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WidgetApiTest {

    private static final String CHANNELS = "/api/widget/channels/";
    private static final String CONVERSATIONS = "/api/widget/conversations";
    private static final String TOKEN = "X-Visitor-Token";
    private static final String ANA_EMAIL = "ana@example.com";
    private static final String ANA_RUT = "11.111.111-1";
    /** A valid RUT (check digit 5), different from {@link #ANA_RUT}. */
    private static final String OTHER_RUT = "12.345.678-5";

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
    private JdbcClient jdbc;

    @Autowired
    private FakeAssistantGate gate;

    /** Held: these tests play the assistant's part themselves. */
    @Autowired
    private TestAssistantExecutor assistantExecutor;

    private ConversationFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
        gate.reset();
        assistantExecutor.hold();
    }

    @AfterEach
    void resetGate() {
        gate.reset();
        assistantExecutor.release();
    }

    @Test
    void theChannelNamesTheAssistantOfEachAreaOnlyWhenItAttends() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);

        mvc.perform(get(CHANNELS + scene.key()).with(widget()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teams[0].assistantName").doesNotExist())
                .andExpect(jsonPath("$.teams[1].assistantName").doesNotExist());

        gate.attendWith("Lía");
        mvc.perform(get(CHANNELS + scene.key()).with(widget()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teams[0].name").value("Ventas"))
                .andExpect(jsonPath("$.teams[0].assistantName").value("Lía"))
                .andExpect(jsonPath("$.teams[1].assistantName").value("Lía"));
    }

    @Test
    void theChannelIsDescribedInTheOrderOfItsAreasWithoutInternalData() throws Exception {
        Scene scene = scene(FieldMode.REQUIRED, FieldMode.OPTIONAL, FieldMode.HIDDEN);

        mvc.perform(get(CHANNELS + scene.key()).with(widget()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Chat de la tienda"))
                .andExpect(jsonPath("$.welcomeMessage").value("Hola, ¿en qué te ayudamos?"))
                .andExpect(jsonPath("$.nameField").value("REQUIRED"))
                .andExpect(jsonPath("$.emailField").value("OPTIONAL"))
                .andExpect(jsonPath("$.rutField").value("HIDDEN"))
                .andExpect(jsonPath("$.teams.length()").value(2))
                .andExpect(jsonPath("$.teams[0].id").value(scene.ventas().toString()))
                .andExpect(jsonPath("$.teams[0].name").value("Ventas"))
                .andExpect(jsonPath("$.teams[1].id").value(scene.sac().toString()))
                .andExpect(jsonPath("$.teams[1].name").value("SAC"))
                .andExpect(jsonPath("$.allowedOrigins").doesNotExist())
                .andExpect(jsonPath("$.publicKey").doesNotExist());
    }

    @Test
    void unknownDisabledOrSuspendedChannelsAreNotFound() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        String body = startBody(scene.key(), scene.sac(), "Hola");

        mvc.perform(get(CHANNELS + "pk_no_existe").with(widget()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Este chat no está disponible."));

        fixtures.setChannelEnabled(scene.organization(), scene.channel().id(), false);
        mvc.perform(get(CHANNELS + scene.key()).with(widget())).andExpect(status().isNotFound());
        start(body, null).andExpect(status().isNotFound());
        fixtures.setChannelEnabled(scene.organization(), scene.channel().id(), true);
        mvc.perform(get(CHANNELS + scene.key()).with(widget())).andExpect(status().isOk());

        fixtures.suspend(scene.organization());
        mvc.perform(get(CHANNELS + scene.key()).with(widget()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Este chat no está disponible."));
        start(body, null).andExpect(status().isNotFound());
        fixtures.reactivate(scene.organization());
        mvc.perform(get(CHANNELS + scene.key()).with(widget())).andExpect(status().isOk());
    }

    @Test
    void startNamesEachFieldThatIsWrong() throws Exception {
        Scene scene = scene(FieldMode.REQUIRED, FieldMode.REQUIRED, FieldMode.REQUIRED);
        String key = scene.key();
        UUID sac = scene.sac();
        String longName = "a".repeat(121);
        String longMessage = "a".repeat(4001);

        assertStartRejected(
                json("publicKey", key, "name", "Ana", "email", ANA_EMAIL, "rut", ANA_RUT, "message", "Hola"),
                "teamId",
                "Elige un área.");
        assertStartRejected(
                json(
                        "publicKey",
                        key,
                        "teamId",
                        UUID.randomUUID(),
                        "name",
                        "Ana",
                        "email",
                        ANA_EMAIL,
                        "rut",
                        ANA_RUT,
                        "message",
                        "Hola"),
                "teamId",
                "Elige un área.");
        assertStartRejected(
                json("publicKey", key, "teamId", sac, "email", ANA_EMAIL, "rut", ANA_RUT, "message", "Hola"),
                "name",
                "Escribe tu nombre.");
        assertStartRejected(
                json(
                        "publicKey",
                        key,
                        "teamId",
                        sac,
                        "name",
                        longName,
                        "email",
                        ANA_EMAIL,
                        "rut",
                        ANA_RUT,
                        "message",
                        "Hola"),
                "name",
                "Usa como máximo 120 caracteres.");
        assertStartRejected(
                json("publicKey", key, "teamId", sac, "name", "Ana", "rut", ANA_RUT, "message", "Hola"),
                "email",
                "Escribe tu correo.");
        assertStartRejected(
                json(
                        "publicKey",
                        key,
                        "teamId",
                        sac,
                        "name",
                        "Ana",
                        "email",
                        "no-es-correo",
                        "rut",
                        ANA_RUT,
                        "message",
                        "Hola"),
                "email",
                "Revisa tu correo.");
        assertStartRejected(
                json("publicKey", key, "teamId", sac, "name", "Ana", "email", ANA_EMAIL, "message", "Hola"),
                "rut",
                "Escribe tu RUT.");
        assertStartRejected(
                json(
                        "publicKey",
                        key,
                        "teamId",
                        sac,
                        "name",
                        "Ana",
                        "email",
                        ANA_EMAIL,
                        "rut",
                        "11.111.111-2",
                        "message",
                        "Hola"),
                "rut",
                "Revisa tu RUT.");
        assertStartRejected(
                json("publicKey", key, "teamId", sac, "name", "Ana", "email", ANA_EMAIL, "rut", ANA_RUT),
                "message",
                "Escribe tu mensaje.");
        assertStartRejected(
                json(
                        "publicKey",
                        key,
                        "teamId",
                        sac,
                        "name",
                        "Ana",
                        "email",
                        ANA_EMAIL,
                        "rut",
                        ANA_RUT,
                        "message",
                        "   "),
                "message",
                "Escribe tu mensaje.");
        assertStartRejected(
                json(
                        "publicKey",
                        key,
                        "teamId",
                        sac,
                        "name",
                        "Ana",
                        "email",
                        ANA_EMAIL,
                        "rut",
                        ANA_RUT,
                        "message",
                        longMessage),
                "message",
                "Tu mensaje es demasiado largo.");
    }

    @Test
    void theContactsDataIsNormalizedBeforeItIsStored() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);

        Visit visit = begin(json(
                "publicKey", scene.key(),
                "teamId", scene.sac(),
                "name", "  Ana Pérez  ",
                "email", "  ANA@Example.COM ",
                "rut", "11.111.111-1",
                "message", "Hola"));

        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT name FROM contact WHERE id = (SELECT contact_id FROM conversation WHERE id = ?)",
                        String.class,
                        UUID.fromString(visit.conversation())))
                .isEqualTo("Ana Pérez");
        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT email FROM contact WHERE id = (SELECT contact_id FROM conversation WHERE id = ?)",
                        String.class,
                        UUID.fromString(visit.conversation())))
                .isEqualTo(ANA_EMAIL);
        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT rut FROM contact WHERE id = (SELECT contact_id FROM conversation WHERE id = ?)",
                        String.class,
                        UUID.fromString(visit.conversation())))
                .isEqualTo("11111111-1");
    }

    @Test
    void theFirstStartIssuesATokenAndLaterStartsKeepTheVisitor() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit first = begin(startBody(scene.key(), scene.sac(), "Hola"));

        start(startBody(scene.key(), scene.ventas(), "Otra consulta"), first.token())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.conversation.teamName").value("Ventas"));

        visitor(get(CONVERSATIONS), first.token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void theVisitorApiNeedsTheTokenOfAVisitor() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit visit = begin(startBody(scene.key(), scene.sac(), "Hola"));
        String messages = CONVERSATIONS + "/" + visit.conversation() + "/messages";
        String message = json("body", "Hola otra vez");
        String read = json("messageId", visit.firstMessage());

        for (String token : new String[] {null, "token-falso"}) {
            visitor(get(CONVERSATIONS), token).andExpect(status().isUnauthorized());
            visitor(get(messages), token).andExpect(status().isUnauthorized());
            visitor(post(messages).contentType(MediaType.APPLICATION_JSON).content(message), token)
                    .andExpect(status().isUnauthorized());
            visitor(
                            post(CONVERSATIONS + "/" + visit.conversation() + "/read")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(read),
                            token)
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void aVisitorAsksForAPersonOnlyInTheirOwnAssistantConversation() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        gate.attendWith("Lía");
        Visit visit = begin(startBody(scene.key(), scene.sac(), "Hola"));
        Visit other = begin(startBody(scene.key(), scene.sac(), "Soy otra persona"));
        UUID conversation = UUID.fromString(visit.conversation());
        String handoff = CONVERSATIONS + "/" + visit.conversation() + "/handoff";

        for (String token : new String[] {null, "token-falso"}) {
            visitor(post(handoff), token).andExpect(status().isUnauthorized());
        }
        visitor(post(handoff), other.token()).andExpect(status().isNotFound());
        assertThat(statusOf(scene, conversation)).isEqualTo("AI");

        visitor(post(handoff), visit.token()).andExpect(status().isNoContent());
        assertThat(statusOf(scene, conversation)).isEqualTo("WAITING");
        visitor(post(handoff), visit.token()).andExpect(status().isNoContent());
        visitor(get(CONVERSATIONS), visit.token())
                .andExpect(jsonPath("$[0].status").value("WAITING"));
    }

    @Test
    void aVisitorCannotReachTheConversationsOfAnotherVisitor() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit ana = begin(startBody(scene.key(), scene.sac(), "Soy Ana"));
        Visit other = begin(startBody(scene.key(), scene.sac(), "Soy otra persona"));
        String anaMessages = CONVERSATIONS + "/" + ana.conversation() + "/messages";

        visitor(get(anaMessages), other.token()).andExpect(status().isNotFound());
        visitor(
                        post(anaMessages)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json("body", "Intrusa")),
                        other.token())
                .andExpect(status().isNotFound());
        visitor(
                        post(CONVERSATIONS + "/" + ana.conversation() + "/read")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json("messageId", ana.firstMessage())),
                        other.token())
                .andExpect(status().isNotFound());

        visitor(get(CONVERSATIONS), other.token())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(other.conversation()));
        visitor(get(anaMessages), ana.token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].body").value("Soy Ana"));
    }

    @Test
    void aTokenOfAnotherChannelCannotReachTheConversation() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        ChannelView second = fixtures.channel(
                scene.organization(),
                scene.owner(),
                fixtures.site(scene.organization(), scene.owner(), scene.company(), "Norte")
                        .id(),
                List.of(scene.sac()));
        Visit first = begin(startBody(scene.key(), scene.sac(), "Canal uno"));
        Visit elsewhere = begin(startBody(second.publicKey(), scene.sac(), "Canal dos"));

        // A token of another channel is not this visitor's: the start issues a new one
        start(startBody(second.publicKey(), scene.sac(), "Otra vez"), first.token())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty());
        visitor(get(CONVERSATIONS + "/" + first.conversation() + "/messages"), elsewhere.token())
                .andExpect(status().isNotFound());
        visitor(get(CONVERSATIONS), elsewhere.token())
                .andExpect(jsonPath("$.length()").value(1));
    }

    /**
     * Two visitors typing the same email share one contact (the email is not verified), but never each other's
     * conversations, and the second one does not overwrite the contact's name or RUT.
     */
    @Test
    void aSecondVisitorWithTheSameEmailGetsOwnTokenAndNoAccessToTheFirstOne() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit ana = begin(json(
                "publicKey",
                scene.key(),
                "teamId",
                scene.sac(),
                "name",
                "Ana Pérez",
                "email",
                ANA_EMAIL,
                "rut",
                ANA_RUT,
                "message",
                "Mi pedido llegó roto"));

        MvcResult impostor = start(
                        json(
                                "publicKey",
                                scene.key(),
                                "teamId",
                                scene.sac(),
                                "name",
                                "Otra Persona",
                                "email",
                                "ANA@example.com",
                                "rut",
                                OTHER_RUT,
                                "message",
                                "Quiero hablar con alguien"),
                        null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.messages.length()").value(1))
                .andExpect(jsonPath("$.messages[0].body").value("Quiero hablar con alguien"))
                .andReturn();
        String impostorToken = JsonPath.read(impostor.getResponse().getContentAsString(), "$.token");
        String impostorConversation = JsonPath.read(impostor.getResponse().getContentAsString(), "$.conversation.id");
        assertThat(impostorToken).isNotEqualTo(ana.token());

        visitor(get(CONVERSATIONS), impostorToken)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(impostorConversation));
        visitor(get(CONVERSATIONS + "/" + ana.conversation() + "/messages"), impostorToken)
                .andExpect(status().isNotFound());
        visitor(get(CONVERSATIONS), ana.token())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(ana.conversation()));

        // Same contact underneath, separate tokens on top; the contact keeps what its first visitor gave
        UUID anaContact = fixtures.read(
                scene.organization(),
                "SELECT contact_id FROM conversation WHERE id = ?",
                UUID.class,
                UUID.fromString(ana.conversation()));
        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT count(*) FROM conversation WHERE contact_id = ?",
                        Long.class,
                        anaContact))
                .isEqualTo(2L);
        assertThat(fixtures.read(
                        scene.organization(), "SELECT name FROM contact WHERE id = ?", String.class, anaContact))
                .isEqualTo("Ana Pérez");
        assertThat(fixtures.read(
                        scene.organization(), "SELECT rut FROM contact WHERE id = ?", String.class, anaContact))
                .isEqualTo("11111111-1");
        assertThat(fixtures.read(
                        scene.organization(), "SELECT email FROM contact WHERE id = ?", String.class, anaContact))
                .isEqualTo(ANA_EMAIL);
    }

    @Test
    void aClosedConversationReopensInTheQueueWhenItsVisitorWrites() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit visit = begin(startBody(scene.key(), scene.sac(), "Hola"));
        UUID conversation = UUID.fromString(visit.conversation());
        fixtures.write(
                scene.organization(),
                "UPDATE conversation SET status = 'CLOSED', assigned_member_id = ?, closed_at = now() WHERE id = ?",
                scene.ownerMember(),
                conversation);

        visitor(
                        post(CONVERSATIONS + "/" + visit.conversation() + "/messages")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json("body", "¿Siguen ahí?")),
                        visit.token())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderType").value("CONTACT"));

        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT status FROM conversation WHERE id = ?",
                        String.class,
                        conversation))
                .isEqualTo("WAITING");
        assertThat(fixtures.read(
                        scene.organization(),
                        "SELECT count(*) FROM conversation WHERE id = ? AND assigned_member_id IS NULL AND closed_at IS NULL",
                        Long.class,
                        conversation))
                .isEqualTo(1L);
        visitor(get(CONVERSATIONS), visit.token())
                .andExpect(jsonPath("$[0].status").value("WAITING"));
    }

    @Test
    void theVisitorsUnreadCountIsTheMembersMessagesAfterTheirReadPointer() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit visit = begin(startBody(scene.key(), scene.sac(), "Hola"));
        UUID conversation = UUID.fromString(visit.conversation());
        String insertReply =
                "INSERT INTO message (organization_id, conversation_id, sender_type, sender_member_id, body)"
                        + " VALUES (?, ?, 'MEMBER', ?, 'Hola, te ayudo')";
        fixtures.write(scene.organization(), insertReply, scene.organization(), conversation, scene.ownerMember());
        fixtures.write(scene.organization(), insertReply, scene.organization(), conversation, scene.ownerMember());
        fixtures.write(
                scene.organization(),
                "INSERT INTO message (organization_id, conversation_id, sender_type, body) VALUES (?, ?, 'SYSTEM', 'Nota')",
                scene.organization(),
                conversation);

        visitor(get(CONVERSATIONS), visit.token())
                .andExpect(jsonPath("$[0].unread").value(2));

        String firstReply = fixtures.read(
                scene.organization(),
                "SELECT id::text FROM message WHERE conversation_id = ? AND sender_type = 'MEMBER' ORDER BY id LIMIT 1",
                String.class,
                conversation);
        visitor(
                        post(CONVERSATIONS + "/" + visit.conversation() + "/read")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json("messageId", firstReply)),
                        visit.token())
                .andExpect(status().isNoContent());

        visitor(get(CONVERSATIONS), visit.token())
                .andExpect(jsonPath("$[0].unread").value(1));
    }

    @Test
    void messagesAfterReturnsOnlyTheNewerOnes() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit visit = begin(startBody(scene.key(), scene.sac(), "Primero"));
        String messages = CONVERSATIONS + "/" + visit.conversation() + "/messages";
        String second = postMessage(visit, "Segundo");
        String third = postMessage(visit, "Tercero");

        visitor(get(messages), visit.token())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].body").value("Primero"))
                .andExpect(jsonPath("$[2].body").value("Tercero"));
        visitor(get(messages).param("after", visit.firstMessage()), visit.token())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second))
                .andExpect(jsonPath("$[1].id").value(third));
        visitor(get(messages).param("after", third), visit.token())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void visitorMessagesAreValidatedAndVisitorsCanMarkTheirOwnAsRead() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
        Visit visit = begin(startBody(scene.key(), scene.sac(), "Hola"));
        String messages = CONVERSATIONS + "/" + visit.conversation() + "/messages";

        visitor(post(messages).contentType(MediaType.APPLICATION_JSON).content(json("body", null)), visit.token())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.message").value("Escribe tu mensaje."));
        visitor(post(messages).contentType(MediaType.APPLICATION_JSON).content(json("body", " \n ")), visit.token())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.message").value("Escribe tu mensaje."));
        visitor(
                        post(messages).contentType(MediaType.APPLICATION_JSON).content(json("body", "a".repeat(4001))),
                        visit.token())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.message").value("Tu mensaje es demasiado largo."));
        visitor(
                        post(messages).contentType(MediaType.APPLICATION_JSON).content(json("body", "a".repeat(4000))),
                        visit.token())
                .andExpect(status().isCreated());

        visitor(
                        post(CONVERSATIONS + "/" + visit.conversation() + "/read")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json("messageId", visit.firstMessage())),
                        visit.token())
                .andExpect(status().isNoContent());
    }

    @Test
    void widgetResponsesSetNoCookiesAndCanOnlyBeFramedByTheChannelsDocument() throws Exception {
        Scene scene = scene(FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);

        mvc.perform(get(CHANNELS + scene.key()).with(widget()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().doesNotExist("X-Frame-Options"))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")));

        Visit visit = begin(startBody(scene.key(), scene.sac(), "Hola"));
        start(startBody(scene.key(), scene.sac(), "Otra"), visit.token())
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")));
        visitor(get(CONVERSATIONS), visit.token())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")));
    }

    private String statusOf(Scene scene, UUID conversation) {
        return fixtures.read(
                scene.organization(), "SELECT status FROM conversation WHERE id = ?", String.class, conversation);
    }

    private void assertStartRejected(String body, String field, String message) throws Exception {
        start(body, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors." + field).value(message));
    }

    private String postMessage(Visit visit, String body) throws Exception {
        String content = visitor(
                        post(CONVERSATIONS + "/" + visit.conversation() + "/messages")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json("body", body)),
                        visit.token())
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(content, "$.id");
    }

    private ResultActions start(String body, String token) throws Exception {
        return visitor(
                post(CONVERSATIONS).contentType(MediaType.APPLICATION_JSON).content(body), token);
    }

    private Visit begin(String body) throws Exception {
        String content = start(body, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = JsonPath.read(content, "$.token");
        String conversation = JsonPath.read(content, "$.conversation.id");
        String firstMessage = JsonPath.read(content, "$.messages[0].id");
        return new Visit(token, conversation, firstMessage);
    }

    /** Sends a request as the widget host, with the visitor token header when there is one. */
    private ResultActions visitor(MockHttpServletRequestBuilder request, String token) throws Exception {
        request.with(widget());
        if (token != null) {
            request.header(TOKEN, token);
        }
        return mvc.perform(request);
    }

    private static String startBody(String publicKey, UUID team, String message) {
        return json("publicKey", publicKey, "teamId", team, "message", message);
    }

    private static RequestPostProcessor widget() {
        return request -> {
            request.setServerName(WIDGET_HOST);
            return request;
        };
    }

    /** A channel with two areas (Ventas first, then SAC) for a fresh organization. */
    private Scene scene(FieldMode name, FieldMode email, FieldMode rut) {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID sac = fixtures.team(organization, actor, company, "SAC");
        UUID ventas = fixtures.team(organization, actor, company, "Ventas");
        SiteView site = fixtures.site(organization, actor, company, "Centro");
        ChannelView channel = fixtures.channel(organization, actor, site.id(), List.of(ventas, sac), name, email, rut);
        return new Scene(organization, actor, owner.id(), company, sac, ventas, channel);
    }

    private record Scene(
            UUID organization,
            Actor owner,
            UUID ownerMember,
            UUID company,
            UUID sac,
            UUID ventas,
            ChannelView channel) {
        String key() {
            return channel.publicKey();
        }
    }

    private record Visit(String token, String conversation, String firstMessage) {}
}
