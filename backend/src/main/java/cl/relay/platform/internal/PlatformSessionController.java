package cl.relay.platform.internal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * JSON login of the platform admin. The session lives in Postgres (Spring Session); the SPA only holds its HttpOnly
 * cookie. Failed logins always get the same 401, whatever the reason (locked accounts included).
 */
@RestController
@RequestMapping(PlatformSessionController.PATH)
class PlatformSessionController {

    static final String PATH = "/api/platform/session";

    record LoginRequest(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 200) String password) {}

    record SessionResponse(String email) {}

    private final PlatformLogin platformLogin;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();
    /** Same settings as the chain's {@code csrf.spa()} repository: the token cookie is replaced on login and logout. */
    private final CsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();

    PlatformSessionController(PlatformLogin platformLogin) {
        this.platformLogin = platformLogin;
    }

    @GetMapping
    SessionResponse current(Authentication authentication) {
        return new SessionResponse(PlatformLogin.emailOf(authentication.getName()));
    }

    @PostMapping
    ResponseEntity<SessionResponse> login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        Optional<String> email = platformLogin.authenticate(body.email(), body.password());
        if (email.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                PlatformLogin.principalName(email.get()),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + PlatformLogin.ROLE)));
        // New session id on login (session fixation), then a new CSRF token for the authenticated session
        request.getSession();
        request.changeSessionId();
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        return ResponseEntity.ok(new SessionResponse(email.get()));
    }

    @DeleteMapping
    ResponseEntity<Void> logout(
            Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        return ResponseEntity.noContent().build();
    }
}
