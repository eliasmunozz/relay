package cl.relay.panel.internal;

import cl.relay.members.Membership;
import cl.relay.members.Memberships;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserSessions;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads the session's membership again on every panel request: if it is still active (and so is the organization),
 * the request gets the member's role as authorities and runs with that organization bound for RLS. Otherwise the
 * request has no member authorities (403 on member endpoints).
 */
class PanelMembershipFilter extends OncePerRequestFilter {

    static final String MEMBERSHIP_ATTRIBUTE = Membership.class.getName();

    private final Memberships memberships;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    PanelMembershipFilter(Memberships memberships) {
        this.memberships = memberships;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<Membership> membership = membership(request);
        if (membership.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        Membership member = membership.get();
        request.setAttribute(MEMBERSHIP_ATTRIBUTE, member);
        actAsMember(member);
        try {
            TenantContext.callAs(member.organizationId(), () -> {
                chain.doFilter(request, response);
                return null;
            });
        } catch (IOException | ServletException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException(e);
        }
    }

    private Optional<Membership> membership(HttpServletRequest request) {
        Authentication authentication = contextHolder.getContext().getAuthentication();
        if (authentication == null || !has(authentication, PanelAuthorities.PANEL_USER)) {
            return Optional.empty();
        }
        UUID userId = UserSessions.userIdOf(authentication.getName());
        HttpSession session = request.getSession(false);
        if (userId == null || session == null) {
            return Optional.empty();
        }
        if (!(session.getAttribute(PanelAuthorities.ORGANIZATION_ATTRIBUTE) instanceof UUID organizationId)) {
            return Optional.empty();
        }
        // An inactive membership just gives no member authorities; the choice stays, so re-enabling restores access
        return memberships.activeMembership(userId, organizationId);
    }

    /** For this request only: the stored session keeps just the login step. */
    private void actAsMember(Membership membership) {
        Authentication stored = contextHolder.getContext().getAuthentication();
        List<GrantedAuthority> authorities = new ArrayList<>(stored.getAuthorities());
        authorities.add(new SimpleGrantedAuthority(PanelAuthorities.MEMBER));
        authorities.add(new SimpleGrantedAuthority("ROLE_" + membership.role().name()));
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(stored.getPrincipal(), null, authorities));
        contextHolder.setContext(context);
    }

    static boolean has(Authentication authentication, String authority) {
        return authentication.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }
}
