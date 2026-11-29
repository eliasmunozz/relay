package cl.relay.platform.internal;

import cl.relay.users.LoginLockout;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "platform_admin")
class PlatformAdmin {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected PlatformAdmin() {}

    PlatformAdmin(String email, String passwordHash) {
        this.email = email;
        this.passwordHash = passwordHash;
    }

    String email() {
        return email;
    }

    String passwordHash() {
        return passwordHash;
    }

    boolean enabled() {
        return enabled;
    }

    boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Same rule as panel users: the last allowed failure locks the account; failures while locked change nothing. */
    void registerFailedLogin(Instant now) {
        if (isLocked(now)) {
            return;
        }
        failedLoginCount++;
        if (failedLoginCount >= LoginLockout.MAX_FAILED_LOGINS) {
            lockedUntil = now.plus(LoginLockout.LOCK_DURATION);
            failedLoginCount = 0;
        }
    }

    void registerSuccessfulLogin() {
        failedLoginCount = 0;
        lockedUntil = null;
    }
}
