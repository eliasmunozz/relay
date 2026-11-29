package cl.relay.panel.internal;

import cl.relay.members.Memberships;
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
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Panel host only. Public: the Angular app, login, password recovery and invitation links. Everything else in the
 * panel API needs a session, and past the login steps an active membership, read again on every request.
 */
@Configuration(proxyBeanMethods = false)
class PanelSecurityConfig {

    static final int PANEL_CHAIN_ORDER = 20;

    static final String SESSION = "/api/panel/session";
    static final String SESSION_ORGANIZATION = "/api/panel/session/organization";
    static final String MY_PASSWORD = "/api/panel/me/password";
    static final String PASSWORD_RESET = "/api/panel/password-reset";
    static final String PASSWORD_RESET_CONFIRM = "/api/panel/password-reset/confirm";
    static final String INVITATION_LOOKUP = "/api/panel/invitations/lookup";
    static final String INVITATION_ACCEPT = "/api/panel/invitations/accept";

    private static final String[] PUBLIC_POSTS = {
        SESSION, PASSWORD_RESET, PASSWORD_RESET_CONFIRM, INVITATION_LOOKUP, INVITATION_ACCEPT
    };

    @Bean
    @Order(PANEL_CHAIN_ORDER)
    SecurityFilterChain panelSecurityFilterChain(
            HttpSecurity http,
            HostProperties hosts,
            Memberships memberships,
            Clock clock,
            @Value("${relay.security.login-rate-limit-per-minute:10}") int loginRateLimit)
            throws Exception {
        HostSecurity.forHost(http, Host.PANEL, hosts)
                .addFilterBefore(new RateLimitFilter(publicPosts(), loginRateLimit, clock), CsrfFilter.class)
                .addFilterBefore(new PanelMembershipFilter(memberships), AuthorizationFilter.class)
                .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.POST, PUBLIC_POSTS)
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, SESSION)
                        .authenticated()
                        .requestMatchers(HttpMethod.DELETE, SESSION)
                        .authenticated()
                        .requestMatchers(HttpMethod.PUT, MY_PASSWORD)
                        .authenticated()
                        .requestMatchers(HttpMethod.PUT, SESSION_ORGANIZATION)
                        .hasAuthority(PanelAuthorities.PANEL_USER)
                        .requestMatchers("/api/panel/members/**", "/api/panel/invitations/**", "/api/panel/insights/**")
                        .hasAnyRole("OWNER", "ADMIN")
                        // Every member reads the structure (the service filters it); owners and admins manage it
                        .requestMatchers(
                                "/api/panel/companies/**",
                                "/api/panel/sites/**",
                                "/api/panel/teams/**",
                                "/api/panel/channels/**",
                                "/api/panel/holidays/**")
                        .hasAnyRole("OWNER", "ADMIN")
                        .requestMatchers("/api/panel/**")
                        .hasAuthority(PanelAuthorities.MEMBER)
                        .requestMatchers(HttpMethod.GET, "/ws/panel")
                        .hasAuthority(PanelAuthorities.MEMBER)
                        .requestMatchers("/ws/**")
                        .denyAll()
                        // Each host only reaches its own API prefix, whatever its session holds
                        .requestMatchers("/api/**")
                        .denyAll()
                        .requestMatchers("/error")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/**")
                        .permitAll()
                        .anyRequest()
                        .denyAll());
        return http.build();
    }

    private static RequestMatcher publicPosts() {
        PathPatternRequestMatcher.Builder post = PathPatternRequestMatcher.withDefaults();
        RequestMatcher[] matchers = new RequestMatcher[PUBLIC_POSTS.length];
        for (int i = 0; i < PUBLIC_POSTS.length; i++) {
            matchers[i] = post.matcher(HttpMethod.POST, PUBLIC_POSTS[i]);
        }
        return new OrRequestMatcher(matchers);
    }
}
