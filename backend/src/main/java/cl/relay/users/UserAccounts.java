package cl.relay.users;

import cl.relay.users.internal.AppUser;
import cl.relay.users.internal.AppUserRepository;
import cl.relay.users.internal.PasswordResetToken;
import cl.relay.users.internal.PasswordResetTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Panel user accounts: login check with lockout, passwords and password recovery. */
@Service
public class UserAccounts {

    public static final Duration RESET_LINK_VALIDITY = Duration.ofHours(1);

    private final AppUserRepository users;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordEncoder passwordEncoder;
    private final UserSessions sessions;
    private final Clock clock;
    /** Compared against when the email is unknown, so both cases take about as long. */
    private final String unknownUserHash;

    UserAccounts(
            AppUserRepository users,
            PasswordResetTokenRepository resetTokens,
            PasswordEncoder passwordEncoder,
            UserSessions sessions,
            Clock clock) {
        this.users = users;
        this.resetTokens = resetTokens;
        this.passwordEncoder = passwordEncoder;
        this.sessions = sessions;
        this.clock = clock;
        this.unknownUserHash = passwordEncoder.encode(SecureTokens.newToken());
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> find(UUID id) {
        return users.findById(id).map(UserAccounts::account);
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> findByEmail(String email) {
        return users.findByEmail(normalizeEmail(email)).map(UserAccounts::account);
    }

    /**
     * The account for these credentials, or empty when the email is unknown, the password is wrong or the account is
     * locked. Callers answer every empty result the same way.
     */
    @Transactional
    public Optional<UserAccount> authenticate(String email, String password) {
        Instant now = clock.instant();
        Optional<AppUser> found = users.lockByEmail(normalizeEmail(email));
        if (found.isEmpty()) {
            matches(password, unknownUserHash);
            return Optional.empty();
        }
        AppUser user = found.get();
        boolean matches = matches(password, user.passwordHash());
        if (user.isLocked(now)) {
            return Optional.empty();
        }
        if (!matches) {
            user.registerFailedLogin(now);
            return Optional.empty();
        }
        user.registerSuccessfulLogin();
        return Optional.of(account(user));
    }

    /**
     * A new account. {@code temporary}: someone else chose the password, so the first login only allows changing
     * it. Callers check first that the email has no account.
     */
    @Transactional
    public UserAccount create(String name, String email, String password, boolean temporary) {
        PasswordPolicy.check("password", password);
        AppUser user = users.saveAndFlush(
                new AppUser(normalizeEmail(email), name.strip(), passwordEncoder.encode(password), temporary));
        return account(user);
    }

    /**
     * The user changes their own password. {@code currentPassword} is only optional while a temporary password is
     * pending (they just logged in with it). Closes their other sessions.
     */
    @Transactional
    public UserAccount changePassword(
            UUID userId, @Nullable String currentPassword, String newPassword, @Nullable String keepSessionId) {
        AppUser user = users.lockById(userId).orElseThrow();
        if (!user.mustChangePassword() || currentPassword != null) {
            if (currentPassword == null || currentPassword.isBlank()) {
                throw new InvalidFieldException("currentPassword", "Escribe tu contraseña actual.");
            }
            if (!matches(currentPassword, user.passwordHash())) {
                throw new InvalidFieldException("currentPassword", "La contraseña actual no es correcta.");
            }
        }
        PasswordPolicy.check("newPassword", newPassword);
        if (matches(newPassword, user.passwordHash())) {
            throw new InvalidFieldException("newPassword", "Debe ser distinta de la actual.");
        }
        user.changePassword(passwordEncoder.encode(newPassword));
        sessions.revokeOthers(userId, keepSessionId);
        return account(user);
    }

    /** Someone who manages the user sets a temporary password: every session of the user is closed. */
    @Transactional
    public void setTemporaryPassword(UUID userId, String password) {
        PasswordPolicy.check("password", password);
        AppUser user = users.lockById(userId).orElseThrow();
        user.setTemporaryPassword(passwordEncoder.encode(password));
        sessions.revokeAll(userId);
    }

    /** A recovery link for this email, replacing earlier ones; empty when the email has no account. */
    @Transactional
    public Optional<PasswordResetLink> startPasswordReset(String email) {
        return users.findByEmail(normalizeEmail(email)).map(user -> {
            resetTokens.deleteUnusedByUserId(user.id());
            String token = SecureTokens.newToken();
            Instant now = clock.instant();
            resetTokens.save(
                    new PasswordResetToken(user.id(), SecureTokens.hash(token), now, now.plus(RESET_LINK_VALIDITY)));
            return new PasswordResetLink(user.email(), user.name(), token);
        });
    }

    /** Completes a recovery: the user chose a new password. Every session of the user is closed. */
    @Transactional
    public void completePasswordReset(String token, String newPassword) {
        Instant now = clock.instant();
        PasswordResetToken resetToken = resetTokens
                .lockByTokenHash(SecureTokens.hash(token == null ? "" : token))
                .filter(found -> found.isUsable(now))
                .orElseThrow(LinkExpiredException::new);
        PasswordPolicy.check("newPassword", newPassword);
        AppUser user = users.lockById(resetToken.userId()).orElseThrow();
        user.changePassword(passwordEncoder.encode(newPassword));
        resetToken.markUsed(now);
        resetTokens.deleteUnusedByUserId(user.id());
        sessions.revokeAll(user.id());
    }

    /** Raw token for the email link; it is not stored. */
    public record PasswordResetLink(String email, String name, String token) {}

    private boolean matches(String raw, String hash) {
        return raw != null && PasswordPolicy.fitsBcrypt(raw) && passwordEncoder.matches(raw, hash);
    }

    private static UserAccount account(AppUser user) {
        return new UserAccount(user.id(), user.email(), user.name(), user.mustChangePassword());
    }
}
