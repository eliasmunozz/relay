package cl.relay.widget.internal;

import cl.relay.conversations.VisitorTokens;
import cl.relay.web.Host;
import cl.relay.web.HostProperties;
import cl.relay.web.HostSecurity;
import cl.relay.web.RateLimitFilter;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Widget host only. Stateless and without cookies, so there is no CSRF to defend: the visitor token is a header the
 * browser never adds by itself. Public: the channel settings, starting a conversation, the iframe document, static
 * files and the socket (authenticated in CONNECT). Starting conversations and posting messages are rate limited.
 */
@Configuration(proxyBeanMethods = false)
class WidgetSecurityConfig {

    static final int WIDGET_CHAIN_ORDER = 30;

    @Bean
    @Order(WIDGET_CHAIN_ORDER)
    SecurityFilterChain widgetSecurityFilterChain(
            HttpSecurity http,
            HostProperties hosts,
            VisitorTokens tokens,
            Clock clock,
            @Value("${relay.widget.start-rate-limit-per-minute:10}") int startLimit,
            @Value("${relay.widget.message-rate-limit-per-minute:60}") int messageLimit)
            throws Exception {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        HostSecurity.forHost(http, Host.WIDGET, hosts)
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                // frame-ancestors decides who may frame the iframe document; X-Frame-Options would forbid everyone
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                .addFilterBefore(
                        new RateLimitFilter(
                                paths.matcher(HttpMethod.POST, WidgetApiController.CONVERSATIONS), startLimit, clock),
                        AuthorizationFilter.class)
                .addFilterBefore(
                        new RateLimitFilter(
                                paths.matcher(HttpMethod.POST, WidgetApiController.CONVERSATIONS + "/*/messages"),
                                messageLimit,
                                clock),
                        AuthorizationFilter.class)
                .addFilterBefore(new VisitorTokenFilter(tokens), AuthorizationFilter.class)
                .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.GET, WidgetApiController.CHANNELS + "/*")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, WidgetApiController.CONVERSATIONS)
                        .permitAll()
                        .requestMatchers("/api/widget/**")
                        .hasAuthority(VisitorTokenFilter.AUTHORITY)
                        .requestMatchers("/api/**")
                        .denyAll()
                        .requestMatchers(HttpMethod.GET, "/ws/widget")
                        .permitAll()
                        .requestMatchers("/ws/**")
                        .denyAll()
                        .requestMatchers("/error")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/**")
                        .permitAll()
                        .anyRequest()
                        .denyAll());
        return http.build();
    }
}
