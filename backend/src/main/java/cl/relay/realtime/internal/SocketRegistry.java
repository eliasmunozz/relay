package cl.relay.realtime.internal;

import cl.relay.realtime.Presence;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

/**
 * Open sockets, checked again every minute: a subscription authorized earlier keeps receiving messages, so a member
 * who was disabled or logged out, or a visitor whose token expired, must be disconnected.
 */
@Component
class SocketRegistry implements Presence {

    private static final Logger log = LoggerFactory.getLogger(SocketRegistry.class);

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final SocketAccess access;
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

    SocketRegistry(SocketAccess access) {
        this.access = access;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("stomp-heartbeat-");
        scheduler.initialize();
    }

    TaskScheduler scheduler() {
        return scheduler;
    }

    WebSocketHandler track(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                sessions.put(session.getId(), session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                sessions.remove(session.getId());
                super.afterConnectionClosed(session, status);
            }
        };
    }

    @Scheduled(fixedDelayString = "${relay.realtime.revalidate-every:PT1M}")
    void revalidate() {
        sessions.values().forEach(session -> {
            Object client = session.getAttributes().get(SocketClient.ATTRIBUTE);
            try {
                if (!(client instanceof SocketClient socketClient) || !access.stillValid(socketClient)) {
                    session.close(CloseStatus.POLICY_VIOLATION.withReason("Access revoked"));
                }
            } catch (IOException | RuntimeException e) {
                log.debug("Could not check or close socket {}", session.getId(), e);
            }
        });
    }

    @Override
    public Set<UUID> onlineMembers() {
        return sessions.values().stream()
                .filter(WebSocketSession::isOpen)
                .map(session -> session.getAttributes().get(SocketClient.ATTRIBUTE))
                .filter(client -> client instanceof SocketClient c && c.memberId() != null)
                .map(client -> ((SocketClient) client).memberId())
                .collect(Collectors.toUnmodifiableSet());
    }

    int openSockets() {
        return sessions.size();
    }
}
