package cl.relay.widget.internal;

import cl.relay.conversations.AssistantGate;
import cl.relay.conversations.ChannelUnavailableException;
import cl.relay.conversations.ConversationNotFoundException;
import cl.relay.conversations.InvalidVisitorInputException;
import cl.relay.conversations.VisitorConversationView;
import cl.relay.conversations.VisitorMessageView;
import cl.relay.conversations.VisitorSession;
import cl.relay.conversations.WidgetConversations;
import cl.relay.conversations.WidgetConversations.StartRequest;
import cl.relay.conversations.WidgetConversations.Started;
import cl.relay.conversations.WidgetConversations.WidgetChannel;
import cl.relay.structure.FieldMode;
import cl.relay.tenancy.TenantContext;
import cl.relay.web.Problems;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The visitor API, used by the widget iframe. Visitor input is untrusted: the service validates every field. */
@RestController
class WidgetApiController {

    static final String CHANNELS = "/api/widget/channels";
    static final String CONVERSATIONS = "/api/widget/conversations";

    record ChannelResponse(
            String name,
            String welcomeMessage,
            FieldMode nameField,
            FieldMode emailField,
            FieldMode rutField,
            List<TeamStatus> teams) {}

    /**
     * An area the visitor may choose, whether someone attends it now (the visitor can always leave a message), and the
     * name of the assistant when it would take the conversation instead.
     */
    record TeamStatus(
            UUID id,
            String name,
            Availability.Status status,
            @Nullable String assistantName) {}

    record StartBody(
            String publicKey,
            @Nullable UUID teamId,
            @Nullable String name,
            @Nullable String email,
            @Nullable String rut,
            @Nullable String message) {}

    record MessageBody(@Nullable String body) {}

    record ReadBody(@Nullable UUID messageId) {}

    private final WidgetConversations widget;
    private final Availability availability;
    private final AssistantGate gate;

    WidgetApiController(WidgetConversations widget, Availability availability, AssistantGate gate) {
        this.widget = widget;
        this.availability = availability;
        this.gate = gate;
    }

    @GetMapping(CHANNELS + "/{publicKey}")
    ChannelResponse channel(@PathVariable String publicKey) {
        WidgetChannel channel = widget.channel(publicKey);
        return new ChannelResponse(
                channel.name(),
                channel.welcomeMessage(),
                channel.nameField(),
                channel.emailField(),
                channel.rutField(),
                channel.teams().stream()
                        .map(team -> new TeamStatus(
                                team.id(),
                                team.name(),
                                availability.of(channel.organizationId(), team.id(), channel.siteId()),
                                assistantName(channel, team.id())))
                        .toList());
    }

    private @Nullable String assistantName(WidgetChannel channel, UUID teamId) {
        return TenantContext.callAs(
                channel.organizationId(), () -> gate.attending(channel.organizationId(), channel.siteId(), teamId));
    }

    /** Works with or without a token; a new token comes back when the visitor had none for this channel. */
    @PostMapping(CONVERSATIONS)
    ResponseEntity<Started> start(@RequestBody StartBody body, HttpServletRequest request) {
        VisitorSession visitor = (VisitorSession) request.getAttribute(VisitorTokenFilter.VISITOR_ATTRIBUTE);
        Started started = widget.start(
                body.publicKey(),
                visitor,
                new StartRequest(body.teamId(), body.name(), body.email(), body.rut(), body.message()));
        return ResponseEntity.status(HttpStatus.CREATED).body(started);
    }

    @GetMapping(CONVERSATIONS)
    List<VisitorConversationView> conversations(
            @RequestAttribute(VisitorTokenFilter.VISITOR_ATTRIBUTE) VisitorSession visitor) {
        return widget.conversations(visitor);
    }

    @GetMapping(CONVERSATIONS + "/{id}/messages")
    List<VisitorMessageView> messages(
            @PathVariable UUID id,
            @RequestParam(required = false) @Nullable UUID after,
            @RequestAttribute(VisitorTokenFilter.VISITOR_ATTRIBUTE) VisitorSession visitor) {
        return widget.messages(visitor, id, after);
    }

    @PostMapping(CONVERSATIONS + "/{id}/messages")
    ResponseEntity<VisitorMessageView> post(
            @PathVariable UUID id,
            @RequestBody MessageBody body,
            @RequestAttribute(VisitorTokenFilter.VISITOR_ATTRIBUTE) VisitorSession visitor) {
        return ResponseEntity.status(HttpStatus.CREATED).body(widget.post(visitor, id, body.body()));
    }

    @PostMapping(CONVERSATIONS + "/{id}/read")
    ResponseEntity<Void> read(
            @PathVariable UUID id,
            @RequestBody ReadBody body,
            @RequestAttribute(VisitorTokenFilter.VISITOR_ATTRIBUTE) VisitorSession visitor) {
        if (body.messageId() == null) {
            throw new InvalidVisitorInputException("messageId", "Falta el mensaje.");
        }
        widget.markRead(visitor, id, body.messageId());
        return ResponseEntity.noContent().build();
    }

    /** The visitor asks for a person; a conversation the assistant attends goes to the queue. Idempotent. */
    @PostMapping(CONVERSATIONS + "/{id}/handoff")
    ResponseEntity<Void> handoff(
            @PathVariable UUID id, @RequestAttribute(VisitorTokenFilter.VISITOR_ATTRIBUTE) VisitorSession visitor) {
        widget.requestPerson(visitor, id);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ChannelUnavailableException.class)
    ResponseEntity<ProblemDetail> unavailable() {
        return Problems.of(HttpStatus.NOT_FOUND, "Chat no disponible", "Este chat no está disponible.");
    }

    @ExceptionHandler(ConversationNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound() {
        return Problems.of(HttpStatus.NOT_FOUND, "No encontrada", "Esta conversación no existe.");
    }

    @ExceptionHandler(InvalidVisitorInputException.class)
    ResponseEntity<ProblemDetail> invalid(InvalidVisitorInputException e) {
        return Problems.invalid(e.field(), e.getMessage());
    }
}
