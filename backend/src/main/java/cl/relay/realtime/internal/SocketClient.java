package cl.relay.realtime.internal;

import cl.relay.conversations.VisitorSession;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Who is on the other end of a socket, kept in its session attributes. A member socket remembers its HTTP session and
 * organization; a visitor socket its token, so both can be checked again on every subscription and periodically.
 */
record SocketClient(
        Kind kind,
        @Nullable UUID userId,
        @Nullable UUID organizationId,
        @Nullable UUID memberId,
        @Nullable String httpSessionId,
        @Nullable String visitorToken,
        @Nullable VisitorSession visitor) {

    static final String ATTRIBUTE = SocketClient.class.getName();

    enum Kind {
        MEMBER,
        VISITOR
    }

    static SocketClient member(UUID userId, UUID organizationId, UUID memberId, String httpSessionId) {
        return new SocketClient(Kind.MEMBER, userId, organizationId, memberId, httpSessionId, null, null);
    }

    static SocketClient pendingVisitor() {
        return new SocketClient(Kind.VISITOR, null, null, null, null, null, null);
    }

    SocketClient withVisitor(String token, VisitorSession session) {
        return new SocketClient(Kind.VISITOR, null, session.organizationId(), null, null, token, session);
    }
}
