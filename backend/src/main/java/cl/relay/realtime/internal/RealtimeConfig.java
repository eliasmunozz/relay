package cl.relay.realtime.internal;

import cl.relay.members.Membership;
import cl.relay.realtime.Destinations;
import cl.relay.users.UserSessions;
import cl.relay.web.Host;
import cl.relay.web.HostProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

/**
 * Two STOMP endpoints on one simple broker. {@code /ws/panel} only exists on the panel host behind its security chain
 * (an active member), {@code /ws/widget} only on the widget host (the visitor authenticates in CONNECT). Both check the
 * Origin header against our own hosts, which stops cross-site WebSocket hijacking.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
@EnableScheduling
class RealtimeConfig implements WebSocketMessageBrokerConfigurer {

    static final String PANEL_ENDPOINT = "/ws/panel";
    static final String WIDGET_ENDPOINT = "/ws/widget";
    /** The bean Spring Messaging registers for the STOMP endpoints. */
    private static final String STOMP_MAPPING = "stompWebSocketHandlerMapping";
    /** Same attribute name the panel's membership filter uses. */
    private static final String MEMBERSHIP_ATTRIBUTE = Membership.class.getName();

    private final HostProperties hosts;
    private final StompGuard guard;
    private final SocketRegistry registry;
    private final List<String> panelOrigins;
    private final List<String> widgetOrigins;

    RealtimeConfig(
            HostProperties hosts,
            StompGuard guard,
            SocketRegistry registry,
            @Value("${relay.realtime.panel-origins}") List<String> panelOrigins,
            @Value("${relay.realtime.widget-origins}") List<String> widgetOrigins) {
        this.hosts = hosts;
        this.guard = guard;
        this.registry = registry;
        this.panelOrigins = panelOrigins;
        this.widgetOrigins = widgetOrigins;
    }

    /**
     * The STOMP endpoints are mapped at order 1, after the controllers (order 0), where the SPA's catch-all
     * {@code GET /**} would answer {@code GET /ws/...} with a 404 before any handshake. They are mapped first instead;
     * the security chains still run before them.
     */
    @Bean
    static BeanPostProcessor stompEndpointsFirst() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof SimpleUrlHandlerMapping mapping && STOMP_MAPPING.equals(beanName)) {
                    mapping.setOrder(-1);
                }
                return bean;
            }
        };
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry endpoints) {
        endpoints
                .addEndpoint(PANEL_ENDPOINT)
                .setAllowedOrigins(panelOrigins.toArray(String[]::new))
                .setHandshakeHandler(new MemberUser())
                .addInterceptors(new MemberHandshake());
        endpoints
                .addEndpoint(WIDGET_ENDPOINT)
                .setAllowedOrigins(widgetOrigins.toArray(String[]::new))
                .addInterceptors(new VisitorHandshake());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry broker) {
        // /topic: visitors' conversations; /queue: members' own queues (reached only through /user/queue/...)
        broker.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[] {20_000, 20_000})
                .setTaskScheduler(registry.scheduler());
        // Nothing is handled on the server side of STOMP: StompGuard rejects every SEND
        broker.setApplicationDestinationPrefixes("/app");
        broker.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(guard);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration transport) {
        transport.setMessageSizeLimit(16 * 1024).addDecoratorFactory(registry::track);
    }

    /** A member socket: the request passed the panel chain, whose membership filter left the membership on it. */
    private final class MemberHandshake implements HandshakeInterceptor {

        @Override
        public boolean beforeHandshake(
                ServerHttpRequest request,
                ServerHttpResponse response,
                WebSocketHandler handler,
                Map<String, Object> attributes) {
            if (!(request instanceof ServletServerHttpRequest servlet)) {
                return false;
            }
            HttpServletRequest http = servlet.getServletRequest();
            HttpSession session = http.getSession(false);
            Principal principal = http.getUserPrincipal();
            UUID userId = principal == null ? null : UserSessions.userIdOf(principal.getName());
            if (!hosts.is(Host.PANEL, http.getServerName())
                    || session == null
                    || userId == null
                    || !(http.getAttribute(MEMBERSHIP_ATTRIBUTE) instanceof Membership membership)) {
                return false;
            }
            attributes.put(
                    SocketClient.ATTRIBUTE,
                    SocketClient.member(userId, membership.organizationId(), membership.memberId(), session.getId()));
            return true;
        }

        @Override
        public void afterHandshake(
                ServerHttpRequest request,
                ServerHttpResponse response,
                WebSocketHandler handler,
                Exception exception) {}
    }

    /** The socket user of a member socket is the membership, not the person: their events are per organization. */
    private static final class MemberUser extends DefaultHandshakeHandler {

        @Override
        protected Principal determineUser(
                ServerHttpRequest request, WebSocketHandler handler, Map<String, Object> attributes) {
            if (attributes.get(SocketClient.ATTRIBUTE) instanceof SocketClient client && client.memberId() != null) {
                String name = Destinations.memberUser(client.memberId());
                return () -> name;
            }
            return null;
        }
    }

    /** A visitor socket: nothing is known until CONNECT brings the token. */
    private final class VisitorHandshake implements HandshakeInterceptor {

        @Override
        public boolean beforeHandshake(
                ServerHttpRequest request,
                ServerHttpResponse response,
                WebSocketHandler handler,
                Map<String, Object> attributes) {
            if (!(request instanceof ServletServerHttpRequest servlet)
                    || !hosts.is(Host.WIDGET, servlet.getServletRequest().getServerName())) {
                return false;
            }
            attributes.put(SocketClient.ATTRIBUTE, SocketClient.pendingVisitor());
            return true;
        }

        @Override
        public void afterHandshake(
                ServerHttpRequest request,
                ServerHttpResponse response,
                WebSocketHandler handler,
                Exception exception) {}
    }
}
