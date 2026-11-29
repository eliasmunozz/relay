package cl.relay.panel.internal;

import cl.relay.conversations.ConversationActions;
import cl.relay.conversations.ConversationActions.Assignee;
import cl.relay.conversations.ConversationNotFoundException;
import cl.relay.conversations.ConversationTakenException;
import cl.relay.conversations.ConversationView;
import cl.relay.conversations.Inbox;
import cl.relay.conversations.InvalidAssigneeException;
import cl.relay.conversations.MessageView;
import cl.relay.members.Membership;
import cl.relay.members.Memberships;
import cl.relay.web.Problems;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The inbox of any member. What each one may see and do is decided by {@link Inbox}. */
@RestController
@RequestMapping("/api/panel/conversations")
class PanelConversationController {

    record ReplyRequest(
            @NotBlank(message = "Escribe un mensaje.")
            @Size(max = Inbox.MAX_MESSAGE_LENGTH, message = "Usa como máximo 4000 caracteres.")
            String body) {}

    record ReadRequest(@NotNull UUID messageId) {}

    record ReassignRequest(
            @NotNull(message = "Elige a quién asignarla.") UUID memberId) {}

    private final Inbox inbox;
    private final ConversationActions actions;
    private final Memberships memberships;

    PanelConversationController(Inbox inbox, ConversationActions actions, Memberships memberships) {
        this.inbox = inbox;
        this.actions = actions;
        this.memberships = memberships;
    }

    @GetMapping
    List<ConversationView> open(@CurrentMember Membership member) {
        return inbox.open(member, memberships.teamScope(member));
    }

    @GetMapping("/{id}")
    ConversationView get(@CurrentMember Membership member, @PathVariable UUID id) {
        return inbox.get(member, memberships.teamScope(member), id);
    }

    @GetMapping("/{id}/messages")
    List<MessageView> messages(
            @CurrentMember Membership member,
            @PathVariable UUID id,
            @RequestParam(required = false) @Nullable UUID after) {
        return inbox.messages(member, memberships.teamScope(member), id, after);
    }

    @PostMapping("/{id}/messages")
    ResponseEntity<MessageView> reply(
            @CurrentMember Membership member, @PathVariable UUID id, @Valid @RequestBody ReplyRequest request) {
        MessageView message = inbox.reply(member, memberships.teamScope(member), id, request.body());
        return ResponseEntity.status(HttpStatus.CREATED).body(message);
    }

    @PostMapping("/{id}/read")
    ResponseEntity<Void> read(
            @CurrentMember Membership member, @PathVariable UUID id, @Valid @RequestBody ReadRequest request) {
        inbox.markRead(member, memberships.teamScope(member), id, request.messageId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/take")
    ConversationView take(@CurrentMember Membership member, @PathVariable UUID id) {
        return actions.take(member, memberships.teamScope(member), id);
    }

    @PostMapping("/{id}/release")
    ConversationView release(@CurrentMember Membership member, @PathVariable UUID id) {
        return actions.release(member, memberships.teamScope(member), id);
    }

    @PostMapping("/{id}/close")
    ConversationView close(@CurrentMember Membership member, @PathVariable UUID id) {
        return actions.close(member, memberships.teamScope(member), id);
    }

    /** Who may be given the conversation (for the reassign dialog). */
    @GetMapping("/{id}/assignees")
    List<Assignee> assignees(@CurrentMember Membership member, @PathVariable UUID id) {
        return actions.assignees(member, memberships.teamScope(member), id);
    }

    @PostMapping("/{id}/reassign")
    ConversationView reassign(
            @CurrentMember Membership member, @PathVariable UUID id, @Valid @RequestBody ReassignRequest request) {
        return actions.reassign(member, memberships.teamScope(member), id, request.memberId());
    }

    @ExceptionHandler(ConversationTakenException.class)
    ResponseEntity<ProblemDetail> taken() {
        return Problems.of(
                HttpStatus.CONFLICT, "Ya cambió", "Otro ejecutivo ya la tomó o la movió. Revisa la bandeja.");
    }

    @ExceptionHandler(InvalidAssigneeException.class)
    ResponseEntity<ProblemDetail> invalidAssignee() {
        return Problems.invalid("memberId", "Elige a alguien activo que atienda esta área en este sitio.");
    }

    @ExceptionHandler(ConversationNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound() {
        return Problems.of(HttpStatus.NOT_FOUND, "No encontrada", "Esta conversación no existe o ya no la ves.");
    }
}
