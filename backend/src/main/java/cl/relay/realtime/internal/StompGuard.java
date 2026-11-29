package cl.relay.realtime.internal;

import cl.relay.conversations.VisitorTokens;
import java.security.Principal;
import java.util.Map;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * Every inbound STOMP frame passes here. CONNECT: a visitor socket must present its token (a member socket was
 * authenticated by the HTTP handshake). SUBSCRIBE: only the destinations of {@code Destinations}, each authorized
 * against the database. SEND: never; messages are posted through the REST APIs (CSRF, validation, rate limits).
 */
@Component
class StompGuard implements ChannelInterceptor {

    static final String TOKEN_HEADER = "token";

    private final SocketAccess access;
    private final VisitorTokens visitorTokens;

    StompGuard(SocketAccess access, VisitorTokens visitorTokens) {
        this.access = access;
        this.visitorTokens = visitorTokens;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (stomp == null || stomp.getCommand() == null) {
            return message;
        }
        Map<String, Object> attributes = stomp.getSessionAttributes();
        SocketClient client = attributes == null ? null : (SocketClient) attributes.get(SocketClient.ATTRIBUTE);
        if (client == null) {
            throw new MessageDeliveryException("Unknown socket");
        }
        StompCommand command = stomp.getCommand();
        switch (command) {
            case CONNECT, STOMP -> connect(stomp, client, attributes);
            case SUBSCRIBE -> {
                if (!access.maySubscribe(client, stomp.getDestination())) {
                    throw new MessageDeliveryException("Subscription not allowed");
                }
            }
            case SEND -> throw new MessageDeliveryException("Clients do not send over STOMP");
            default -> {
                // UNSUBSCRIBE, DISCONNECT, ACK, NACK and heartbeats need no checks
            }
        }
        return message;
    }

    private void connect(StompHeaderAccessor stomp, SocketClient client, Map<String, Object> attributes) {
        if (client.kind() == SocketClient.Kind.MEMBER) {
            if (access.member(client).isEmpty()) {
                throw new MessageDeliveryException("Not a member anymore");
            }
            return;
        }
        String token = stomp.getFirstNativeHeader(TOKEN_HEADER);
        var visitor = visitorTokens
                .authenticate(token)
                .orElseThrow(() -> new MessageDeliveryException("Invalid visitor token"));
        attributes.put(SocketClient.ATTRIBUTE, client.withVisitor(token, visitor));
        Principal principal = () -> "visitor:" + visitor.tokenId();
        stomp.setUser(principal);
    }
}
