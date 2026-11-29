package cl.relay.members;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Who may manage whom. The owner manages admins and agents; an admin manages agents only. Nobody acts on the owner
 * (except a platform admin setting a temporary password) or on themselves, and only the owner changes roles.
 */
final class MemberRules {

    private MemberRules() {}

    /** Roles the actor may give to a new member or invitation. The owner role only exists once, from the platform. */
    static Set<Role> assignableRoles(Actor actor, boolean ownerExists) {
        if (actor.isPlatform()) {
            return ownerExists ? EnumSet.of(Role.ADMIN, Role.AGENT) : EnumSet.allOf(Role.class);
        }
        return switch (actor.role()) {
            case OWNER -> EnumSet.of(Role.ADMIN, Role.AGENT);
            case ADMIN -> EnumSet.of(Role.AGENT);
            case AGENT -> EnumSet.noneOf(Role.class);
        };
    }

    /** Disable, enable and access by area. */
    static boolean canManage(Actor actor, UUID targetId, Role targetRole) {
        if (targetId.equals(actor.memberId())) {
            return false;
        }
        if (actor.isPlatform()) {
            return targetRole != Role.OWNER;
        }
        return switch (actor.role()) {
            case OWNER -> targetRole != Role.OWNER;
            case ADMIN -> targetRole == Role.AGENT;
            case AGENT -> false;
        };
    }

    /** A temporary password: a platform admin may also set the owner's. */
    static boolean canSetPassword(Actor actor, UUID targetId, Role targetRole) {
        return actor.isPlatform() || canManage(actor, targetId, targetRole);
    }

    static boolean canChangeRole(Actor actor, UUID targetId, Role targetRole, Role newRole) {
        if (targetRole == Role.OWNER || newRole == Role.OWNER || targetId.equals(actor.memberId())) {
            return false;
        }
        return actor.isPlatform() || actor.role() == Role.OWNER;
    }
}
