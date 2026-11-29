package cl.relay.panel.internal;

import cl.relay.members.Actor;
import cl.relay.members.InvitationCreated;
import cl.relay.members.InvitationView;
import cl.relay.members.Invitations;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberCreated;
import cl.relay.members.MemberStatus;
import cl.relay.members.MemberView;
import cl.relay.members.Membership;
import cl.relay.members.NewMember;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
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
 * Team of the organization, for its owner and admins (the chain allows nothing else under these paths). The rules of
 * who may manage whom are in the members module; this controller only maps them to HTTP.
 */
@RestController
@RequestMapping("/api/panel")
class PanelTeamController {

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

    record RoleRequest(@NotNull(message = "Elige un rol.") Role role) {}

    record PasswordRequest(
            @NotBlank(message = "Escribe la contraseña.") @Size(max = 200, message = "Usa entre 10 y 64 caracteres.")
            String password) {}

    record AccessRequest(
            @NotNull(message = "Elige un área.") UUID teamId,
            @Nullable UUID siteId) {}

    record TeamAccessRequest(
            @NotNull(message = "Elige las áreas.")
            List<@NotNull(message = "Elige un área.") @Valid AccessRequest> access) {}

    record InvitationRequest(
            @NotBlank(message = "Escribe el correo.")
            @Email(message = "Revisa el correo.")
            @Size(max = 254, message = "Revisa el correo.")
            String email,

            @NotNull(message = "Elige un rol.") Role role) {}

    private final MemberAdministration administration;
    private final Invitations invitations;

    PanelTeamController(MemberAdministration administration, Invitations invitations) {
        this.administration = administration;
        this.invitations = invitations;
    }

    @GetMapping("/members")
    List<MemberView> members(@CurrentMember Membership member) {
        return administration.list(Actor.of(member));
    }

    @PostMapping("/members")
    ResponseEntity<MemberCreated> addMember(
            @Valid @RequestBody NewMemberRequest body, @CurrentMember Membership member) {
        MemberCreated created = administration.create(
                Actor.of(member), new NewMember(body.name(), body.email(), body.role(), body.password()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/members/{id}/role")
    MemberView changeRole(
            @PathVariable UUID id, @Valid @RequestBody RoleRequest body, @CurrentMember Membership member) {
        return administration.changeRole(Actor.of(member), id, body.role());
    }

    @PostMapping("/members/{id}/disable")
    MemberView disable(@PathVariable UUID id, @CurrentMember Membership member) {
        return administration.changeStatus(Actor.of(member), id, MemberStatus.DISABLED);
    }

    @PostMapping("/members/{id}/enable")
    MemberView enable(@PathVariable UUID id, @CurrentMember Membership member) {
        return administration.changeStatus(Actor.of(member), id, MemberStatus.ACTIVE);
    }

    @PutMapping("/members/{id}/password")
    ResponseEntity<Void> setTemporaryPassword(
            @PathVariable UUID id, @Valid @RequestBody PasswordRequest body, @CurrentMember Membership member) {
        administration.setTemporaryPassword(Actor.of(member), id, body.password());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/members/{id}/team-access")
    MemberView replaceTeamAccess(
            @PathVariable UUID id, @Valid @RequestBody TeamAccessRequest body, @CurrentMember Membership member) {
        List<TeamAccessEntry> entries = body.access().stream()
                .map(entry -> new TeamAccessEntry(entry.teamId(), entry.siteId()))
                .toList();
        return administration.replaceTeamAccess(Actor.of(member), id, entries);
    }

    @GetMapping("/invitations")
    List<InvitationView> invitations(@CurrentMember Membership member) {
        return invitations.list(Actor.of(member));
    }

    @PostMapping("/invitations")
    ResponseEntity<InvitationCreated> invite(
            @Valid @RequestBody InvitationRequest body, @CurrentMember Membership member) {
        InvitationCreated created = invitations.invite(Actor.of(member), body.email(), body.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/invitations/{id}")
    ResponseEntity<Void> revoke(@PathVariable UUID id, @CurrentMember Membership member) {
        invitations.revoke(Actor.of(member), id);
        return ResponseEntity.noContent().build();
    }
}
