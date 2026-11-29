package cl.relay.members;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Who performs a member action in an organization: one of its members, or a platform admin. */
public record Actor(
        UUID organizationId,
        @Nullable UUID memberId,
        @Nullable Role role) {

    public static Actor platform(UUID organizationId) {
        return new Actor(organizationId, null, null);
    }

    public static Actor of(Membership membership) {
        return new Actor(membership.organizationId(), membership.memberId(), membership.role());
    }

    public boolean isPlatform() {
        return memberId == null;
    }
}
