package cl.relay.widget.internal;

import cl.relay.conversations.VisitorTokens;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/** Authenticates the visitor of a widget API request from the token header, for that request only. */
class VisitorTokenFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Visitor-Token";
    static final String VISITOR_ATTRIBUTE = "cl.relay.widget.visitor";
    static final String AUTHORITY = "VISITOR";

    private final VisitorTokens tokens;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    VisitorTokenFilter(VisitorTokens tokens) {
        this.tokens = tokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = request.getHeader(HEADER);
        if (token != null) {
            tokens.authenticate(token).ifPresent(visitor -> {
                request.setAttribute(VISITOR_ATTRIBUTE, visitor);
                SecurityContext context = contextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        "visitor:" + visitor.tokenId(), null, List.of(new SimpleGrantedAuthority(AUTHORITY))));
                contextHolder.setContext(context);
            });
        }
        chain.doFilter(request, response);
    }
}
