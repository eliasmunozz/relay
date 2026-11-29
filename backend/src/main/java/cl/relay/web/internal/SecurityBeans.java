package cl.relay.web.internal;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration(proxyBeanMethods = false)
class SecurityBeans {

    /** Hashes are stored as {@code {bcrypt}…}, so the algorithm can change later without breaking old hashes. */
    @Bean
    PasswordEncoder passwordEncoder(@Value("${relay.security.bcrypt-strength:10}") int strength) {
        return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(strength)));
    }

    /**
     * Session cookie, set explicitly: Spring Boot 4.1.1 left {@code server.servlet.session.cookie.*} out of Spring
     * Session's serializer (no HttpOnly, Secure or SameSite). No Domain attribute, so each host gets its own cookie.
     * Secure also works on http://*.localhost in development (browsers treat localhost as a secure context).
     */
    @Bean
    CookieSerializer sessionCookieSerializer() {
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName("SESSION");
        serializer.setCookiePath("/");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setUseSecureCookie(true);
        serializer.setSameSite("Strict");
        return serializer;
    }
}
