package cl.relay.users.internal;

import cl.relay.users.LoginLockout;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private String email;

    @Column(nullable = false)
    private String name;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AppUser() {}

    public AppUser(String email, String name, String passwordHash, boolean mustChangePassword) {
        this.email = email;
        this.name = name;
        this.passwordHash = passwordHash;
        this.mustChangePassword = mustChangePassword;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID id() {
        return id;
    }

    public String email() {
        return email;
    }

    public String name() {
        return name;
    }

    public String passwordHash() {
        return passwordHash;
    }

    public boolean mustChangePassword() {
        return mustChangePassword;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Counts a failed login; the last allowed failure locks the account (failures while locked change nothing). */
    public void registerFailedLogin(Instant now) {
        if (isLocked(now)) {
            return;
        }
        failedLoginCount++;
        if (failedLoginCount >= LoginLockout.MAX_FAILED_LOGINS) {
            lockedUntil = now.plus(LoginLockout.LOCK_DURATION);
            failedLoginCount = 0;
        }
    }

    public void registerSuccessfulLogin() {
        failedLoginCount = 0;
        lockedUntil = null;
    }

    /** A password the user chose: it ends any pending forced change and any lockout. */
    public void changePassword(String newHash) {
        passwordHash = newHash;
        mustChangePassword = false;
        registerSuccessfulLogin();
    }

    /** A password someone else chose: the next login only allows changing it. */
    public void setTemporaryPassword(String newHash) {
        passwordHash = newHash;
        mustChangePassword = true;
        registerSuccessfulLogin();
    }
}
