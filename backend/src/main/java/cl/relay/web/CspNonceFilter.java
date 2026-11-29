package cl.relay.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Content-Security-Policy of each host, with a fresh nonce per response. The SPA controller writes the same nonce into
 * {@code index.html} ({@code ngCspNonce}), so Angular can add its component styles without {@code unsafe-inline}.
 */
public class CspNonceFilter extends OncePerRequestFilter {

    public static final String NONCE_ATTRIBUTE = CspNonceFilter.class.getName() + ".nonce";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Host host;

    public CspNonceFilter(Host host) {
        this.host = host;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        String nonce = Base64.getEncoder().encodeToString(bytes);
        request.setAttribute(NONCE_ATTRIBUTE, nonce);
        response.setHeader("Content-Security-Policy", policy(host, nonce));
        chain.doFilter(request, response);
    }

    static String policy(Host host, String nonce) {
        return switch (host) {
            case PANEL, PLATFORM -> appPolicy(nonce, "'self'") + "; frame-ancestors 'none'";
            case WIDGET -> widgetPolicy(nonce, "'none'");
        };
    }

    /**
     * The widget's policy. Only its iframe document is framable, by the origins of its channel; every other widget
     * response keeps {@code 'none'}. The iframe never submits forms.
     */
    public static String widgetPolicy(String nonce, String frameAncestors) {
        return appPolicy(nonce, "'none'") + "; frame-ancestors " + frameAncestors;
    }

    /** {@code connect-src 'self'} also covers the WebSocket of the same host. */
    private static String appPolicy(String nonce, String formAction) {
        return "default-src 'self'; script-src 'self' 'nonce-" + nonce + "'; style-src 'self' 'nonce-" + nonce
                + "'; img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self';"
                + " form-action " + formAction;
    }
}
