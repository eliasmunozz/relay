package cl.relay.devdata.internal;

import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Writes the example data at startup in local development ({@code relay.dev.seed.enabled=true} with the dev profile).
 * Never active in production: the profile and the property are both set only in {@code application-dev.properties}.
 */
@Component
@Profile("dev")
@ConditionalOnBooleanProperty("relay.dev.seed.enabled")
class DemoDataRunner implements ApplicationRunner {

    private final DemoDataSeeder seeder;
    private final boolean reset;

    DemoDataRunner(
            JdbcClient jdbc,
            TransactionTemplate tx,
            Clock clock,
            PasswordEncoder passwordEncoder,
            @Value("${relay.dev.seed.password}") String password,
            @Value("${relay.dev.seed.reset:false}") boolean reset) {
        this.seeder = new DemoDataSeeder(jdbc, tx, clock, passwordEncoder.encode(password));
        this.reset = reset;
    }

    @Override
    public void run(ApplicationArguments args) {
        seeder.seed(reset);
    }
}
