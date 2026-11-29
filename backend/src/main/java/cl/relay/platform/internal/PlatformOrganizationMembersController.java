package cl.relay.platform.internal;

import cl.relay.members.Actor;
import cl.relay.members.InvitationCreated;
import cl.relay.members.InvitationView;
import cl.relay.members.Invitations;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberCreated;
import cl.relay.members.MemberView;
import cl.relay.members.NewMember;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.tenancy.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Members and invitations of any organization, for a platform admin. Every call first checks that the organization
 * exists, then runs with it bound (RLS) as the platform actor.
 */
@RestController
@RequestMapping(PlatformOrganizationMembersController.PATH)
class PlatformOrganizationMembersController {

    static final String PATH = "/api/platform/organizations/{id}";

    record NewMemberRequest(
            @NotBlank(message = "Escribe el nombre.") @Size(max = 120, message = "Usa como máximo 120 caracteres.")
            String name,

            @NotBlank(message = "Escribe el correo.")
            @Email(message = "Revisa el correo.")
            @Size(max = 254, message = "Revisa el correo.")
            String email,

            @NotNull(message = "Elige un rol.") Role role,

            @NotBlank(message = "Escribe la contraseña.") @Size(max = 200, message = "Usa entre 10 y 64 caracteres.")
            String password) {}

    record PasswordRequest(
            @NotBlank(message = "Escribe la contraseña.") @Size(max = 200, message = "Usa entre 10 y 64 caracteres.")
            String password) {}

    record InvitationRequest(
            @NotBlank(message = "Escribe el correo.")
            @Email(message = "Revisa el correo.")
            @Size(max = 254, message = "Revisa el correo.")
            String email,

            @NotNull(message = "Elige un rol.") Role role) {}

    private final OrganizationService organizations;
    private final MemberAdministration administration;
    private final Invitations invitations;

    PlatformOrganizationMembersController(
            OrganizationService organizations, MemberAdministration administration, Invitations invitations) {
        this.organizations = organizations;
        this.administration = administration;
        this.invitations = invitations;
    }

    @GetMapping("/members")
    List<MemberView> members(@PathVariable UUID id) {
        Actor actor = platformActor(id);
        return TenantContext.callAs(id, () -> administration.list(actor));
    }

    @PostMapping("/members")
    ResponseEntity<MemberCreated> addMember(@PathVariable UUID id, @Valid @RequestBody NewMemberRequest body) {
        Actor actor = platformActor(id);
        MemberCreated created = TenantContext.callAs(
                id,
                () -> administration.create(
                        actor, new NewMember(body.name(), body.email(), body.role(), body.password())));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/members/{memberId}/password")
    ResponseEntity<Void> setTemporaryPassword(
            @PathVariable UUID id, @PathVariable UUID memberId, @Valid @RequestBody PasswordRequest body) {
        Actor actor = platformActor(id);
        TenantContext.runAs(id, () -> administration.setTemporaryPassword(actor, memberId, body.password()));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/invitations")
    List<InvitationView> invitations(@PathVariable UUID id) {
        Actor actor = platformActor(id);
        return TenantContext.callAs(id, () -> invitations.list(actor));
    }

    @PostMapping("/invitations")
    ResponseEntity<InvitationCreated> invite(@PathVariable UUID id, @Valid @RequestBody InvitationRequest body) {
        Actor actor = platformActor(id);
        InvitationCreated created =
                TenantContext.callAs(id, () -> invitations.invite(actor, body.email(), body.role()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/invitations/{invitationId}")
    ResponseEntity<Void> revoke(@PathVariable UUID id, @PathVariable UUID invitationId) {
        Actor actor = platformActor(id);
        TenantContext.runAs(id, () -> invitations.revoke(actor, invitationId));
        return ResponseEntity.noContent().build();
    }

    /** 404 for an unknown organization, before any member or invitation is touched. */
    private Actor platformActor(UUID organizationId) {
        organizations.get(organizationId);
        return Actor.platform(organizationId);
    }
}
