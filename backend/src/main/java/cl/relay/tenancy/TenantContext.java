package cl.relay.tenancy;

import java.util.Optional;
import java.util.UUID;

/**
 * The organization (tenant) the current code runs for. Bound for the duration of a request or a STOMP message with
 * {@link #runAs} / {@link #callAs}; every connection taken from the pool while it is bound only sees that
 * organization's rows (RLS on {@code app.organization_id}). At login, before an organization is chosen, the user is
 * bound instead ({@link #callAsUser}, RLS on {@code app.user_id}).
 */
public final class TenantContext {

    private static final ScopedValue<UUID> ORGANIZATION = ScopedValue.newInstance();
    private static final ScopedValue<UUID> USER = ScopedValue.newInstance();

    private TenantContext() {}

    public static Optional<UUID> current() {
        return ORGANIZATION.isBound() ? Optional.of(ORGANIZATION.get()) : Optional.empty();
    }

    public static Optional<UUID> currentUser() {
        return USER.isBound() ? Optional.of(USER.get()) : Optional.empty();
    }

    public static void runAs(UUID organizationId, Runnable action) {
        ScopedValue.where(ORGANIZATION, organizationId).run(action);
    }

    public static <T, X extends Throwable> T callAs(UUID organizationId, ScopedValue.CallableOp<T, X> action) throws X {
        return ScopedValue.where(ORGANIZATION, organizationId).call(action);
    }

    /**
     * Binds only the user, at login: they see their own memberships (to choose an organization) and no organization's
     * data. Panel requests bind the organization alone, so that member queries never mix in other organizations.
     */
    public static <T, X extends Throwable> T callAsUser(UUID userId, ScopedValue.CallableOp<T, X> action) throws X {
        return ScopedValue.where(USER, userId).call(action);
    }
}
