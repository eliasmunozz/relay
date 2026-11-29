package cl.relay.platform.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first platform admin from {@code relay.platform.bootstrap-admin.*} when there is none. Set only in
 * development; in production the first admin is created once from environment variables and they are removed.
 */
@Component
class PlatformAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminBootstrap.class);

    private final PlatformAdminRepository admins;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    PlatformAdminBootstrap(
            PlatformAdminRepository admins,
            PasswordEncoder passwordEncoder,
            @Value("${relay.platform.bootstrap-admin.email:}") String email,
            @Value("${relay.platform.bootstrap-admin.password:}") String password) {
        this.admins = admins;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank() || admins.count() > 0) {
            return;
        }
        admins.save(new PlatformAdmin(PlatformLogin.normalize(email), passwordEncoder.encode(password)));
        log.info("Created the first platform admin: {}", PlatformLogin.normalize(email));
    }
}
