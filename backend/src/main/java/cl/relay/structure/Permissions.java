package cl.relay.structure;

import cl.relay.members.MemberActionForbiddenException;
import cl.relay.members.Role;

/** Only owners and admins change the structure (and see the channels). Platform actors have no role and pass. */
final class Permissions {

    private Permissions() {}

    static void requireManager(Role role) {
        if (role == Role.AGENT) {
            throw new MemberActionForbiddenException("Only owners and admins manage the structure");
        }
    }
}
