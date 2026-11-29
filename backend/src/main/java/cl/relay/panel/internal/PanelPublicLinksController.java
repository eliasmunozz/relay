package cl.relay.panel.internal;

import cl.relay.mail.Mailer;
import cl.relay.members.InvitationPreview;
import cl.relay.members.Invitations;
import cl.relay.users.UserAccounts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public, single-use links of the panel: password recovery and invitations. Tokens travel in the request body
 * (the links carry them in the URL fragment), never in a URL the server logs.
 */
@RestController
class PanelPublicLinksController {

    record PasswordResetRequest(@NotBlank @Size(max = 254) String email) {}

    record PasswordResetConfirmation(
            @NotBlank @Size(max = 200) String token,

            @Size(max = 200, message = "Usa entre 10 y 64 caracteres.")
            String newPassword) {}

    record InvitationToken(@NotBlank @Size(max = 200) String token) {}

    record InvitationAcceptance(
            @NotBlank @Size(max = 200) String token,

            @Size(max = 120, message = "Usa como máximo 120 caracteres.")
            String name,

            @Size(max = 200, message = "Usa entre 10 y 64 caracteres.")
            String password) {}

    private final UserAccounts users;
    private final Invitations invitations;
    private final Mailer mailer;
    private final String panelBaseUrl;

    PanelPublicLinksController(
            UserAccounts users,
            Invitations invitations,
            Mailer mailer,
            @Value("${relay.panel.base-url}") String panelBaseUrl) {
        this.users = users;
        this.invitations = invitations;
        this.mailer = mailer;
        this.panelBaseUrl = panelBaseUrl;
    }

    /** Always 202, so the answer does not reveal whether the email has an account. */
    @PostMapping(PanelSecurityConfig.PASSWORD_RESET)
    ResponseEntity<Void> startPasswordReset(@Valid @RequestBody PasswordResetRequest body) {
        users.startPasswordReset(body.email())
                .ifPresent(link -> mailer.send(link.email(), "Restablece tu contraseña de Relay", """
                        Hola, %s:

                        Para elegir una contraseña nueva, abre este enlace (vence en una hora):

                        %s

                        Si no lo pediste, ignora este correo: tu contraseña no cambia.
                        """.formatted(
                                link.name(), panelBaseUrl + "/restablecer#t=" + link.token())));
        return ResponseEntity.accepted().build();
    }

    @PostMapping(PanelSecurityConfig.PASSWORD_RESET_CONFIRM)
    ResponseEntity<Void> completePasswordReset(@Valid @RequestBody PasswordResetConfirmation body) {
        users.completePasswordReset(body.token(), body.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping(PanelSecurityConfig.INVITATION_LOOKUP)
    InvitationPreview lookupInvitation(@Valid @RequestBody InvitationToken body) {
        return invitations.lookup(body.token());
    }

    @PostMapping(PanelSecurityConfig.INVITATION_ACCEPT)
    ResponseEntity<Void> acceptInvitation(@Valid @RequestBody InvitationAcceptance body) {
        invitations.accept(body.token(), body.name(), body.password());
        return ResponseEntity.noContent().build();
    }
}
