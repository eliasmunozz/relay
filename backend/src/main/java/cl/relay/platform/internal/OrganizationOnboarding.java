package cl.relay.platform.internal;

import cl.relay.members.Actor;
import cl.relay.members.InvitationCreated;
import cl.relay.members.Invitations;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberCreated;
import cl.relay.members.NewMember;
import cl.relay.members.Role;
import cl.relay.organizations.NewOrganization;
import cl.relay.organizations.OrganizationService;
import cl.relay.organizations.OrganizationSummary;
import cl.relay.users.PasswordPolicy;
import cl.relay.users.UserAccount;
import cl.relay.users.UserAccounts;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates an organization together with its owner, in one transaction. The owner gets a temporary password when one
 * is given, or an invitation link otherwise; an email that already has an account is only added as owner.
 */
@Service
public class OrganizationOnboarding {

    /** {@code password} is optional: without it the owner receives an invitation link. */
    public record Owner(String name, String email, @Nullable String password) {}

    /** {@code invitationLink} is only set when the owner was invited. */
    public record Result(
            OrganizationSummary organization,
            boolean ownerExistingUser,
            @Nullable String invitationLink) {}

    private final OrganizationService organizations;
    private final MemberAdministration administration;
    private final Invitations invitations;
    private final UserAccounts users;

    OrganizationOnboarding(
            OrganizationService organizations,
            MemberAdministration administration,
            Invitations invitations,
            UserAccounts users) {
        this.organizations = organizations;
        this.administration = administration;
        this.invitations = invitations;
        this.users = users;
    }

    @Transactional
    public Result create(String name, String slug, Owner owner) {
        boolean hasPassword = owner.password() != null && !owner.password().isBlank();
        Optional<UserAccount> existing = users.findByEmail(owner.email());
        if (existing.isEmpty() && hasPassword) {
            // Checked before anything is written; the field name is the one the form uses
            PasswordPolicy.check("owner.password", owner.password());
        }
        OrganizationSummary organization = organizations.create(new NewOrganization(name, slug));
        Actor actor = Actor.platform(organization.id());
        if (existing.isPresent() || hasPassword) {
            // An existing account keeps its name and password: the password is ignored for it
            MemberCreated created = administration.create(
                    actor, new NewMember(owner.name(), owner.email(), Role.OWNER, hasPassword ? owner.password() : ""));
            return new Result(organization, created.existingUser(), null);
        }
        InvitationCreated invitation = invitations.invite(actor, owner.email(), Role.OWNER);
        return new Result(organization, false, invitation.link());
    }
}
