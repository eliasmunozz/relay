package cl.relay.platform.internal;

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
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/** Platform host only: the Angular app and the login are public, every other API call needs a platform admin. */
@Configuration(proxyBeanMethods = false)
class PlatformSecurityConfig {

    static final int PLATFORM_CHAIN_ORDER = 10;

    @Bean
    @Order(PLATFORM_CHAIN_ORDER)
    SecurityFilterChain platformSecurityFilterChain(
            HttpSecurity http,
            HostProperties hosts,
            Clock clock,
            @Value("${relay.security.login-rate-limit-per-minute:10}") int loginRateLimit)
            throws Exception {
        HostSecurity.forHost(http, Host.PLATFORM, hosts)
                .addFilterBefore(
                        new RateLimitFilter(
                                PathPatternRequestMatcher.withDefaults()
                                        .matcher(HttpMethod.POST, PlatformSessionController.PATH),
                                loginRateLimit,
                                clock),
                        CsrfFilter.class)
                .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.POST, PlatformSessionController.PATH)
                        .permitAll()
                        .requestMatchers("/api/platform/**")
                        .hasRole(PlatformLogin.ROLE)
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
}
