package cl.relay.users;

import java.time.Duration;

/**
 * Lockout after a run of failed logins, for panel users and platform admins alike. Login keeps answering the same
 * generic 401 while the account is locked, so the lock does not reveal which emails exist.
 */
public final class LoginLockout {

    public static final int MAX_FAILED_LOGINS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private LoginLockout() {}
}
