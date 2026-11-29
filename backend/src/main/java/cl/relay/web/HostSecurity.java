package cl.relay.web;

import cl.relay.web.internal.CsrfCookieFilter;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * What every host chain shares: limited to the host, CSP with a per-response nonce, CSRF for an Angular SPA (cookie
 * read by {@code HttpClient}, sent back in a header) and 401 instead of a login redirect, since every client is an SPA
 * or the mobile app.
 */
public final class HostSecurity {

    private HostSecurity() {}

    public static HttpSecurity forHost(HttpSecurity http, Host host, HostProperties hosts) {
        http.securityMatcher(request -> hosts.is(host, request.getServerName()))
                .csrf(csrf -> csrf.spa())
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .addFilterBefore(new CspNonceFilter(host), HeaderWriterFilter.class)
                .headers(headers -> headers.referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN)))
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable());
        return http;
    }
}
