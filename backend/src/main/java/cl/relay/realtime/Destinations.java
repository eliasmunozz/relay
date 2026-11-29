package cl.relay.realtime;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STOMP destinations, the only ones a client may subscribe to. Members get one private queue per socket, filled by
 * the server with exactly what each of them may see; a visitor follows the topic of their own conversation.
 */
public final class Destinations {

    /** What a member subscribes to; Spring maps it to a queue of that socket's user ({@code member:<id>}). */
    public static final String MEMBER_EVENTS = "/user/queue/events";
    /** The same queue, as the server addresses it with {@code convertAndSendToUser}. */
    public static final String MEMBER_QUEUE = "/queue/events";
    /** A conversation, for its visitor: messages and status, without internal data. */
    public static final String VISITOR_CONVERSATION = "/topic/visitor.conversation.";

    private static final Pattern VISITOR_TOPIC = Pattern.compile(
            Pattern.quote(VISITOR_CONVERSATION) + "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    private Destinations() {}

    public static String visitorConversation(UUID conversationId) {
        return VISITOR_CONVERSATION + conversationId;
    }

    public static Optional<UUID> visitorConversationOf(String destination) {
        Matcher matcher = destination == null ? null : VISITOR_TOPIC.matcher(destination);
        return matcher != null && matcher.matches() ? Optional.of(UUID.fromString(matcher.group(1))) : Optional.empty();
    }

    /** The socket user of a member: by membership, so a person in two organizations gets each one's events apart. */
    public static String memberUser(UUID memberId) {
        return "member:" + memberId;
    }
}
