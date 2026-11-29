package cl.relay.realtime.internal;

import cl.relay.conversations.VisitorTokens;
import cl.relay.conversations.WidgetConversations;
import cl.relay.members.Membership;
import cl.relay.members.Memberships;
import cl.relay.realtime.Destinations;
import java.util.Optional;
import java.util.UUID;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Component;

/**
 * Decides whether a socket's client may still be connected and may follow a destination. Checked on every
 * subscription and periodically, from the database: a member who was disabled, logged out or changed organization, or
 * a visitor whose token expired, loses access.
 */
@Component
class SocketAccess {

    private final Memberships memberships;
    private final VisitorTokens visitorTokens;
    private final WidgetConversations widget;
    private final SessionRepository<? extends Session> httpSessions;

    SocketAccess(
            Memberships memberships,
            VisitorTokens visitorTokens,
            WidgetConversations widget,
            SessionRepository<? extends Session> httpSessions) {
        this.memberships = memberships;
        this.visitorTokens = visitorTokens;
        this.widget = widget;
        this.httpSessions = httpSessions;
    }

    /** The member's membership, if their HTTP session still exists and still acts in that organization. */
    Optional<Membership> member(SocketClient client) {
        if (client.kind() != SocketClient.Kind.MEMBER || httpSessions.findById(client.httpSessionId()) == null) {
            return Optional.empty();
        }
        return memberships.activeMembership(client.userId(), client.organizationId());
    }

    boolean stillValid(SocketClient client) {
        return switch (client.kind()) {
            case MEMBER -> member(client).isPresent();
            case VISITOR ->
                client.visitorToken() == null
                        || visitorTokens.authenticate(client.visitorToken()).isPresent();
        };
    }

    boolean maySubscribe(SocketClient client, String destination) {
        return switch (client.kind()) {
            case MEMBER -> member(client).map(m -> memberMay(m, destination)).orElse(false);
            case VISITOR -> {
                Optional<UUID> conversation = Destinations.visitorConversationOf(destination);
                yield client.visitor() != null
                        && conversation.isPresent()
                        && visitorTokens.authenticate(client.visitorToken()).isPresent()
                        && widget.canFollow(client.visitor(), conversation.get());
            }
        };
    }

    /** A member only follows their own queue, whose content the server already filters per member. */
    private boolean memberMay(Membership member, String destination) {
        return Destinations.MEMBER_EVENTS.equals(destination);
    }
}
