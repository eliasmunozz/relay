package cl.relay.panel.internal;

import cl.relay.members.Membership;
import cl.relay.members.Memberships;
import cl.relay.members.Role;
import cl.relay.users.UserAccount;
import cl.relay.users.UserAccounts;
import cl.relay.users.UserSessions;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * JSON login of the panel, in steps: a temporary password must be changed first, then an organization is chosen
 * (automatically when there is only one). The session lives in Postgres; it stores the user and the step, and the
 * chosen organization, whose membership is checked again on every request.
 */
@RestController
class PanelSessionController {

    enum Step {
        CHANGE_PASSWORD,
        CHOOSE_ORGANIZATION,
        NO_ORGANIZATION,
        READY
    }

    record LoginRequest(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 200) String password) {}

    record ChooseOrganizationRequest(@NotNull UUID organizationId) {}

    record ChangePasswordRequest(
            @Size(max = 200) String currentPassword,

            @Size(max = 200, message = "Usa entre 10 y 64 caracteres.")
            String newPassword) {}

    record UserView(UUID id, String name, String email) {}

    record OrganizationOption(UUID id, String name, Role role) {}

    record Current(UUID organizationId, String organizationName, UUID memberId, Role role) {}

    record SessionResponse(
            Step step,
            UserView user,
            List<OrganizationOption> organizations,
            @Nullable Current current) {}

    private final UserAccounts users;
    private final Memberships memberships;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();
    /** Same settings as the chain's {@code csrf.spa()} repository: the token cookie is replaced on login and logout. */
    private final CsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();

    PanelSessionController(UserAccounts users, Memberships memberships) {
        this.users = users;
        this.memberships = memberships;
    }

    @GetMapping(PanelSecurityConfig.SESSION)
    ResponseEntity<SessionResponse> current(Authentication authentication, HttpServletRequest request) {
        return users.find(userIdOf(authentication))
                .map(user -> ResponseEntity.ok(session(user, request)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    /** Same 401 for an unknown email, a wrong password and a locked account. */
    @PostMapping(PanelSecurityConfig.SESSION)
    ResponseEntity<SessionResponse> login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        Optional<UserAccount> account = users.authenticate(body.email(), body.password());
        if (account.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        UserAccount user = account.get();
        // A fresh session (session fixation; nothing of an earlier login carries over), then a new CSRF token
        HttpSession previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        request.getSession(true);
        saveLogin(user, request, response);
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        if (!user.mustChangePassword()) {
            chooseOnlyOrganization(user, request);
        }
        return ResponseEntity.ok(session(user, request));
    }

    @PutMapping(PanelSecurityConfig.SESSION_ORGANIZATION)
    ResponseEntity<SessionResponse> chooseOrganization(
            @Valid @RequestBody ChooseOrganizationRequest body,
            Authentication authentication,
            HttpServletRequest request) {
        UUID userId = userIdOf(authentication);
        Optional<Membership> membership = memberships.activeMembership(userId, body.organizationId());
        if (membership.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        request.getSession().setAttribute(PanelAuthorities.ORGANIZATION_ATTRIBUTE, body.organizationId());
        request.setAttribute(PanelMembershipFilter.MEMBERSHIP_ATTRIBUTE, membership.get());
        return ResponseEntity.ok(session(users.find(userId).orElseThrow(), request));
    }

    @PutMapping(PanelSecurityConfig.MY_PASSWORD)
    SessionResponse changePassword(
            @Valid @RequestBody ChangePasswordRequest body,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        boolean wasTemporary = PanelMembershipFilter.has(authentication, PanelAuthorities.PASSWORD_CHANGE_REQUIRED);
        HttpSession session = request.getSession();
        UserAccount user = users.changePassword(
                userIdOf(authentication), blankToNull(body.currentPassword()), body.newPassword(), session.getId());
        if (wasTemporary) {
            // The session moves up a step: new id and CSRF token for it
            request.changeSessionId();
            saveLogin(user, request, response);
            csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
            chooseOnlyOrganization(user, request);
        }
        return session(user, request);
    }

    @DeleteMapping(PanelSecurityConfig.SESSION)
    ResponseEntity<Void> logout(
            Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        return ResponseEntity.noContent().build();
    }

    private void saveLogin(UserAccount user, HttpServletRequest request, HttpServletResponse response) {
        String authority =
                user.mustChangePassword() ? PanelAuthorities.PASSWORD_CHANGE_REQUIRED : PanelAuthorities.PANEL_USER;
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                UserSessions.principalName(user.id()), null, List.of(new SimpleGrantedAuthority(authority))));
        contextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }

    private void chooseOnlyOrganization(UserAccount user, HttpServletRequest request) {
        List<Membership> options = memberships.activeMembershipsOf(user.id());
        if (options.size() == 1) {
            request.getSession()
                    .setAttribute(
                            PanelAuthorities.ORGANIZATION_ATTRIBUTE,
                            options.getFirst().organizationId());
            request.setAttribute(PanelMembershipFilter.MEMBERSHIP_ATTRIBUTE, options.getFirst());
        }
    }

    private SessionResponse session(UserAccount user, HttpServletRequest request) {
        UserView view = new UserView(user.id(), user.name(), user.email());
        if (user.mustChangePassword()) {
            return new SessionResponse(Step.CHANGE_PASSWORD, view, List.of(), null);
        }
        List<OrganizationOption> options = memberships.activeMembershipsOf(user.id()).stream()
                .map(m -> new OrganizationOption(m.organizationId(), m.organizationName(), m.role()))
                .toList();
        if (request.getAttribute(PanelMembershipFilter.MEMBERSHIP_ATTRIBUTE) instanceof Membership m) {
            Current current = new Current(m.organizationId(), m.organizationName(), m.memberId(), m.role());
            return new SessionResponse(Step.READY, view, options, current);
        }
        return new SessionResponse(
                options.isEmpty() ? Step.NO_ORGANIZATION : Step.CHOOSE_ORGANIZATION, view, options, null);
    }

    private static UUID userIdOf(Authentication authentication) {
        UUID userId = UserSessions.userIdOf(authentication.getName());
        if (userId == null) {
            throw new IllegalStateException("Not a panel principal");
        }
        return userId;
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
