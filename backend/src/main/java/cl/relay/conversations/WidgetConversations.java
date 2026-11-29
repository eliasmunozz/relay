package cl.relay.conversations;

import cl.relay.conversations.ConversationEvents.MessagePosted;
import cl.relay.conversations.internal.ConversationStore;
import cl.relay.structure.FieldMode;
import cl.relay.tenancy.TenantContext;
import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The visitor's side: channel settings for the widget, starting a conversation, and the visitor's own conversations
 * and messages. Everything a visitor sends is untrusted input; it is validated here and only ever shown escaped.
 * Methods bind the channel's organization themselves, so they run outside a transaction.
 */
@Service
public class WidgetConversations {

    public static final int MAX_MESSAGE_LENGTH = 4000;

    /** Why the assistant hands a conversation to a person when the visitor asks for one. */
    static final String PERSON_REQUESTED = "El cliente pidió hablar con una persona.";

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /** Settings the widget needs. {@code allowedOrigins} is for the iframe's frame-ancestors, not for the widget. */
    public record WidgetChannel(
            UUID organizationId,
            UUID channelId,
            UUID siteId,
            String name,
            String welcomeMessage,
            FieldMode nameField,
            FieldMode emailField,
            FieldMode rutField,
            List<TeamOption> teams,
            List<String> allowedOrigins) {}

    public record TeamOption(UUID id, String name) {}

    public record StartRequest(
            @Nullable UUID teamId,
            @Nullable String name,
            @Nullable String email,
            @Nullable String rut,
            @Nullable String message) {}

    /** {@code token} is only set when a new one was issued (the visitor had none for this channel). */
    public record Started(
            @Nullable String token, VisitorConversationView conversation, List<VisitorMessageView> messages) {}

    private final JdbcClient jdbc;
    private final ConversationStore store;
    private final VisitorTokens tokens;
    private final ApplicationEventPublisher events;
    private final AssistantGate gate;
    private final AssistantConversations assistant;
    private final TransactionTemplate transactions;

    WidgetConversations(
            JdbcClient jdbc,
            ConversationStore store,
            VisitorTokens tokens,
            ApplicationEventPublisher events,
            AssistantGate gate,
            AssistantConversations assistant,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.store = store;
        this.tokens = tokens;
        this.events = events;
        this.gate = gate;
        this.assistant = assistant;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Throws {@link ChannelUnavailableException} for an unknown key, a disabled channel or a suspended organization. */
    public WidgetChannel channel(String publicKey) {
        requireNoTransaction();
        if (publicKey == null || publicKey.length() > 100) {
            throw new ChannelUnavailableException();
        }
        record Found(UUID channelId, UUID organizationId) {}
        Found found = jdbc.sql("SELECT channel_id, organization_id FROM widget_channel(?)")
                .param(publicKey)
                .query((rs, row) ->
                        new Found(rs.getObject("channel_id", UUID.class), rs.getObject("organization_id", UUID.class)))
                .optional()
                .orElseThrow(ChannelUnavailableException::new);
        return TenantContext.callAs(
                found.organizationId(),
                () -> transactions.execute(status -> {
                    List<TeamOption> teams = jdbc.sql("""
                            SELECT t.id, t.name FROM channel_team ct JOIN team t ON t.id = ct.team_id
                            WHERE ct.organization_id = ? AND ct.channel_id = ? ORDER BY ct.position, t.name
                            """)
                            .params(found.organizationId(), found.channelId())
                            .query((rs, row) -> new TeamOption(rs.getObject("id", UUID.class), rs.getString("name")))
                            .list();
                    return jdbc.sql("""
                            SELECT site_id, name, welcome_message, name_field, email_field, rut_field, allowed_origins
                            FROM channel WHERE organization_id = ? AND id = ?
                            """)
                            .params(found.organizationId(), found.channelId())
                            .query((rs, row) -> new WidgetChannel(
                                    found.organizationId(),
                                    found.channelId(),
                                    rs.getObject("site_id", UUID.class),
                                    rs.getString("name"),
                                    rs.getString("welcome_message"),
                                    FieldMode.valueOf(rs.getString("name_field")),
                                    FieldMode.valueOf(rs.getString("email_field")),
                                    FieldMode.valueOf(rs.getString("rut_field")),
                                    teams,
                                    strings(rs.getArray("allowed_origins"))))
                            .single();
                }));
    }

    /**
     * Starts a conversation in one of the channel's areas, with the visitor's first message. A visitor with a token of
     * this channel keeps their contact; otherwise a contact is found by email or created, and a token is issued.
     */
    public Started start(String publicKey, @Nullable VisitorSession visitor, StartRequest request) {
        WidgetChannel channel = channel(publicKey);
        VisitorSession current = visitor != null && visitor.channelId().equals(channel.channelId()) ? visitor : null;
        UUID teamId = request.teamId();
        if (teamId == null
                || channel.teams().stream().noneMatch(team -> team.id().equals(teamId))) {
            throw new InvalidVisitorInputException("teamId", "Elige un área.");
        }
        String name = field(
                "name",
                request.name(),
                channel.nameField(),
                "Escribe tu nombre.",
                120,
                "Usa como máximo 120 caracteres.");
        String email =
                field("email", request.email(), channel.emailField(), "Escribe tu correo.", 254, "Revisa tu correo.");
        if (email != null) {
            email = email.toLowerCase(Locale.ROOT);
            if (!EMAIL.matcher(email).matches()) {
                throw new InvalidVisitorInputException("email", "Revisa tu correo.");
            }
        }
        String rut = field("rut", request.rut(), channel.rutField(), "Escribe tu RUT.", 20, "Revisa tu RUT.");
        if (rut != null) {
            rut = Rut.normalize(rut).orElseThrow(() -> new InvalidVisitorInputException("rut", "Revisa tu RUT."));
        }
        String body = messageBody(request.message());
        UUID organizationId = channel.organizationId();
        String finalEmail = email;
        String finalRut = rut;
        return TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    UUID contactId;
                    if (current != null) {
                        // The token's own contact: what the visitor adds fills in what was missing
                        contactId = current.contactId();
                        updateContact(organizationId, contactId, name, finalEmail, finalRut);
                    } else {
                        // Matched by an email nobody verified: joined, never changed
                        contactId = findContactByEmail(organizationId, finalEmail)
                                .orElseGet(() -> insertContact(organizationId, name, finalEmail, finalRut));
                    }
                    VisitorTokens.Issued issued =
                            current == null ? tokens.issue(organizationId, contactId, channel.channelId()) : null;
                    UUID tokenId = issued != null ? issued.id() : current.tokenId();
                    // The site's assistant takes it when it attends this area now; otherwise it waits for a person
                    String initialStatus = statusFor(organizationId, channel.siteId(), teamId);
                    UUID conversationId = jdbc.sql("""
                            INSERT INTO conversation
                                (organization_id, channel_id, site_id, team_id, contact_id, visitor_token_id, status)
                            VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                            """)
                            .params(
                                    organizationId,
                                    channel.channelId(),
                                    channel.siteId(),
                                    teamId,
                                    contactId,
                                    tokenId,
                                    initialStatus)
                            .query(UUID.class)
                            .single();
                    MessageView message =
                            store.insertMessage(organizationId, conversationId, SenderType.CONTACT, null, body);
                    String token = issued != null ? issued.token() : null;
                    ConversationView view =
                            store.view(organizationId, conversationId).orElseThrow();
                    events.publishEvent(new MessagePosted(organizationId, view, message));
                    return new Started(
                            token, visitorView(organizationId, conversationId), List.of(message.forVisitor()));
                }));
    }

    /** The visitor's conversations in this channel, newest first. */
    public List<VisitorConversationView> conversations(VisitorSession visitor) {
        requireNoTransaction();
        return TenantContext.callAs(
                visitor.organizationId(),
                () -> jdbc.sql("""
                        SELECT c.id, c.team_id, t.name AS team_name, c.status, c.created_at,
                               (SELECT count(*) FROM message u
                                WHERE u.conversation_id = c.id AND u.sender_type IN ('MEMBER', 'AI')
                                  AND (c.contact_last_read_id IS NULL OR u.id > c.contact_last_read_id)) AS unread
                        FROM conversation c JOIN team t ON t.id = c.team_id
                        WHERE c.organization_id = ? AND c.visitor_token_id = ?
                        ORDER BY c.created_at DESC LIMIT 20
                        """)
                        .params(visitor.organizationId(), visitor.tokenId())
                        .query((rs, row) -> new VisitorConversationView(
                                rs.getObject("id", UUID.class),
                                rs.getObject("team_id", UUID.class),
                                rs.getString("team_name"),
                                ConversationStatus.valueOf(rs.getString("status")),
                                rs.getTimestamp("created_at").toInstant(),
                                rs.getInt("unread")))
                        .list());
    }

    public List<VisitorMessageView> messages(VisitorSession visitor, UUID conversationId, @Nullable UUID after) {
        requireNoTransaction();
        return TenantContext.callAs(visitor.organizationId(), () -> {
            requireOwn(visitor, conversationId);
            // System notes ("Daniela tomó la conversación") are for members only. A full page of nothing but notes
            // moves the catch-up on to the next page, so they never hide what came after them.
            List<VisitorMessageView> visible = new ArrayList<>();
            UUID cursor = after;
            while (true) {
                List<MessageView> page = store.messages(visitor.organizationId(), conversationId, cursor);
                page.stream()
                        .filter(message -> message.senderType() != SenderType.SYSTEM)
                        .map(MessageView::forVisitor)
                        .forEach(visible::add);
                boolean lastPage = after == null || page.size() < ConversationStore.MESSAGE_PAGE;
                if (!visible.isEmpty() || lastPage) {
                    return visible;
                }
                cursor = page.getLast().id();
            }
        });
    }

    /**
     * A message from the visitor. Writing in a closed conversation reopens it: to the assistant when it attends the
     * area now, else to the area's queue.
     */
    public VisitorMessageView post(VisitorSession visitor, UUID conversationId, String text) {
        requireNoTransaction();
        String body = messageBody(text);
        UUID organizationId = visitor.organizationId();
        return TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    requireOwn(visitor, conversationId);
                    reopenIfClosed(organizationId, conversationId);
                    MessageView message =
                            store.insertMessage(organizationId, conversationId, SenderType.CONTACT, null, body);
                    events.publishEvent(new MessagePosted(
                            organizationId,
                            store.view(organizationId, conversationId).orElseThrow(),
                            message));
                    return message.forVisitor();
                }));
    }

    public void markRead(VisitorSession visitor, UUID conversationId, UUID messageId) {
        requireNoTransaction();
        TenantContext.callAs(
                visitor.organizationId(),
                () -> transactions.execute(status -> {
                    requireOwn(visitor, conversationId);
                    store.markRead(visitor.organizationId(), conversationId, messageId, true);
                    return null;
                }));
    }

    /**
     * The visitor asks for a person: an AI conversation goes back to the area's queue, with a system note for members.
     * Other conversations are left as they are. Throws {@link ConversationNotFoundException} for another visitor's.
     */
    public void requestPerson(VisitorSession visitor, UUID conversationId) {
        requireNoTransaction();
        UUID organizationId = visitor.organizationId();
        TenantContext.runAs(organizationId, () -> requireOwn(visitor, conversationId));
        assistant.handOff(organizationId, conversationId, PERSON_REQUESTED, null, null, null);
    }

    /** Whether the visitor may follow this conversation (STOMP subscription); binds the organization itself. */
    public boolean canFollow(VisitorSession visitor, UUID conversationId) {
        return TenantContext.callAs(visitor.organizationId(), () -> owns(visitor, conversationId));
    }

    private VisitorConversationView visitorView(UUID organizationId, UUID conversationId) {
        return jdbc.sql("""
                        SELECT c.id, c.team_id, t.name AS team_name, c.status, c.created_at,
                               (SELECT count(*) FROM message u
                                WHERE u.conversation_id = c.id AND u.sender_type IN ('MEMBER', 'AI')
                                  AND (c.contact_last_read_id IS NULL OR u.id > c.contact_last_read_id)) AS unread
                        FROM conversation c JOIN team t ON t.id = c.team_id
                        WHERE c.organization_id = ? AND c.id = ?
                        """)
                .params(organizationId, conversationId)
                .query((rs, row) -> new VisitorConversationView(
                        rs.getObject("id", UUID.class),
                        rs.getObject("team_id", UUID.class),
                        rs.getString("team_name"),
                        ConversationStatus.valueOf(rs.getString("status")),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getInt("unread")))
                .single();
    }

    /** The status a new conversation of this area gets: AI when the assistant attends it now, else WAITING. */
    private String statusFor(UUID organizationId, UUID siteId, UUID teamId) {
        return gate.attending(organizationId, siteId, teamId) != null
                ? ConversationStatus.AI.name()
                : ConversationStatus.WAITING.name();
    }

    /** A closed conversation goes back to the assistant when it attends its area now, else to the queue. */
    private void reopenIfClosed(UUID organizationId, UUID conversationId) {
        record Area(UUID siteId, UUID teamId, ConversationStatus status) {}
        Area area = jdbc.sql("SELECT site_id, team_id, status FROM conversation WHERE organization_id = ? AND id = ?")
                .params(organizationId, conversationId)
                .query((rs, row) -> new Area(
                        rs.getObject("site_id", UUID.class),
                        rs.getObject("team_id", UUID.class),
                        ConversationStatus.valueOf(rs.getString("status"))))
                .single();
        if (area.status() != ConversationStatus.CLOSED) {
            return;
        }
        jdbc.sql("""
                        UPDATE conversation SET status = ?, assigned_member_id = NULL, closed_at = NULL
                        WHERE organization_id = ? AND id = ? AND status = 'CLOSED'
                        """)
                .params(statusFor(organizationId, area.siteId(), area.teamId()), organizationId, conversationId)
                .update();
    }

    private void requireOwn(VisitorSession visitor, UUID conversationId) {
        if (!owns(visitor, conversationId)) {
            throw new ConversationNotFoundException();
        }
    }

    private boolean owns(VisitorSession visitor, UUID conversationId) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM conversation
                                       WHERE organization_id = ? AND id = ? AND visitor_token_id = ?)
                        """)
                .params(visitor.organizationId(), conversationId, visitor.tokenId())
                .query(Boolean.class)
                .single();
    }

    /** A new contact; when another visitor created the same email a moment ago, that one. */
    private UUID insertContact(
            UUID organizationId, @Nullable String name, @Nullable String email, @Nullable String rut) {
        return jdbc.sql("""
                        INSERT INTO contact (organization_id, name, email, rut) VALUES (?, ?, ?, ?)
                        ON CONFLICT (organization_id, email) WHERE email IS NOT NULL DO NOTHING RETURNING id
                        """)
                .params(organizationId, name, email, rut)
                .query(UUID.class)
                .optional()
                .or(() -> findContactByEmail(organizationId, email))
                .orElseThrow();
    }

    private Optional<UUID> findContactByEmail(UUID organizationId, @Nullable String email) {
        if (email == null) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT id FROM contact WHERE organization_id = ? AND email = ?")
                .params(organizationId, email)
                .query(UUID.class)
                .optional();
    }

    /**
     * The token's own contact gets what it lacked; what was there stays, since nothing the visitor types is verified.
     * An email already used by another contact is not taken over.
     */
    private void updateContact(
            UUID organizationId, UUID contactId, @Nullable String name, @Nullable String email, @Nullable String rut) {
        jdbc.sql("""
                        UPDATE contact SET name = coalesce(name, ?), rut = coalesce(rut, ?),
                               email = CASE WHEN email IS NULL AND ?::text IS NOT NULL AND NOT EXISTS
                                           (SELECT 1 FROM contact o WHERE o.organization_id = ? AND o.email = ?)
                                       THEN ? ELSE email END
                        WHERE organization_id = ? AND id = ?
                        """)
                .params(name, rut, email, organizationId, email, email, organizationId, contactId)
                .update();
    }

    private static @Nullable String field(
            String field, @Nullable String value, FieldMode mode, String missing, int maxLength, String tooLong) {
        if (mode == FieldMode.HIDDEN) {
            return null;
        }
        String stripped = value == null ? "" : value.strip();
        if (stripped.isEmpty()) {
            if (mode == FieldMode.REQUIRED) {
                throw new InvalidVisitorInputException(field, missing);
            }
            return null;
        }
        if (stripped.length() > maxLength) {
            throw new InvalidVisitorInputException(field, tooLong);
        }
        return stripped;
    }

    private static String messageBody(@Nullable String text) {
        String body = text == null ? "" : text.strip();
        if (body.isEmpty()) {
            throw new InvalidVisitorInputException("message", "Escribe tu mensaje.");
        }
        if (body.length() > MAX_MESSAGE_LENGTH) {
            throw new InvalidVisitorInputException("message", "Tu mensaje es demasiado largo.");
        }
        return body;
    }

    private static List<String> strings(Array array) throws SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    private static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Widget calls bind their own connection: call them outside a transaction");
        }
    }
}
