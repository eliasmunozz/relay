package cl.relay.users;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/**
 * Server sessions of panel users, found through Spring Session's principal name index. The principal name is the user
 * id with a prefix (emails can change; platform admins use another prefix), so it identifies one person everywhere.
 */
@Component
public class UserSessions {

    public static final String PRINCIPAL_PREFIX = "user:";

    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    UserSessions(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = sessions;
    }

    public static String principalName(UUID userId) {
        return PRINCIPAL_PREFIX + userId;
    }

    /** The user id of a panel principal name, or null for any other principal. */
    @Nullable
    public static UUID userIdOf(String principalName) {
        if (principalName == null || !principalName.startsWith(PRINCIPAL_PREFIX)) {
            return null;
        }
        try {
            return UUID.fromString(principalName.substring(PRINCIPAL_PREFIX.length()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public void revokeAll(UUID userId) {
        revokeOthers(userId, null);
    }

    /** Closes every session of the user except {@code keepSessionId} (the one making the change), if given. */
    public void revokeOthers(UUID userId, @Nullable String keepSessionId) {
        sessions.findByPrincipalName(principalName(userId)).keySet().stream()
                .filter(id -> !id.equals(keepSessionId))
                .forEach(sessions::deleteById);
    }
}
