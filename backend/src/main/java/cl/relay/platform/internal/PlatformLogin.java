package cl.relay.platform.internal;

import cl.relay.users.PasswordPolicy;
import cl.relay.users.SecureTokens;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Platform admin login, with the same lockout as panel users. The principal name carries a prefix so platform
 * sessions never share an index entry with panel users (Spring Session indexes sessions by principal name).
 */
@Service
class PlatformLogin {

    static final String PRINCIPAL_PREFIX = "platform:";
    static final String ROLE = "PLATFORM_ADMIN";

    private final PlatformAdminRepository admins;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    /** Compared against when the email is unknown, so both cases take about as long. */
    private final String unknownAdminHash;

    PlatformLogin(PlatformAdminRepository admins, PasswordEncoder passwordEncoder, Clock clock) {
        this.admins = admins;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.unknownAdminHash = passwordEncoder.encode(SecureTokens.newToken());
    }

    /** The admin's email, or empty for unknown email, wrong password, disabled or locked account. */
    @Transactional
    public Optional<String> authenticate(String email, String password) {
        Instant now = clock.instant();
        Optional<PlatformAdmin> found = admins.lockByEmail(normalize(email));
        if (found.isEmpty()) {
            matches(password, unknownAdminHash);
            return Optional.empty();
        }
        PlatformAdmin admin = found.get();
        boolean matches = matches(password, admin.passwordHash());
        if (!admin.enabled() || admin.isLocked(now)) {
            return Optional.empty();
        }
        if (!matches) {
            admin.registerFailedLogin(now);
            return Optional.empty();
        }
        admin.registerSuccessfulLogin();
        return Optional.of(admin.email());
    }

    static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    static String principalName(String email) {
        return PRINCIPAL_PREFIX + email;
    }

    static String emailOf(String principalName) {
        return principalName.startsWith(PRINCIPAL_PREFIX)
                ? principalName.substring(PRINCIPAL_PREFIX.length())
                : principalName;
    }

    private boolean matches(String raw, String hash) {
        return raw != null && PasswordPolicy.fitsBcrypt(raw) && passwordEncoder.matches(raw, hash);
    }
}
