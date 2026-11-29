package cl.relay.support;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.NewMember;
import cl.relay.members.Role;
import cl.relay.organizations.NewOrganization;
import cl.relay.organizations.OrganizationService;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.UUID;

/** Builds organizations and members through the real services, with unique names (tests share the database). */
public final class TestTeams {

    /** Every member created here can log in with this password (after {@link #member}). */
    public static final String PASSWORD = "contraseña-de-prueba";

    public static final String TEMPORARY_PASSWORD = "temporal-de-prueba";

    private final OrganizationService organizations;
    private final MemberAdministration administration;
    private final UserAccounts users;

    public TestTeams(OrganizationService organizations, MemberAdministration administration, UserAccounts users) {
        this.organizations = organizations;
        this.administration = administration;
        this.users = users;
    }

    public static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public static String uniqueEmail(String prefix) {
        return unique(prefix) + "@relay.test";
    }

    public UUID organization() {
        String slug = unique("org");
        return organizations.create(new NewOrganization("Org " + slug, slug)).id();
    }

    /** A member who already chose their own password ({@link #PASSWORD}). */
    public MemberView member(UUID organizationId, Role role) {
        MemberView member = temporaryMember(organizationId, role);
        users.changePassword(member.userId(), null, PASSWORD, null);
        return member;
    }

    /** A member created by someone else: they log in with {@link #TEMPORARY_PASSWORD} and must change it. */
    public MemberView temporaryMember(UUID organizationId, Role role) {
        return addMember(organizationId, uniqueEmail(role.name().toLowerCase()), role);
    }

    /** Adds the account of this email (creating it with the temporary password if new). */
    public MemberView addMember(UUID organizationId, String email, Role role) {
        return TenantContext.callAs(
                organizationId,
                () -> administration
                        .create(
                                Actor.platform(organizationId),
                                new NewMember("Persona " + role, email, role, TEMPORARY_PASSWORD))
                        .member());
    }
}
