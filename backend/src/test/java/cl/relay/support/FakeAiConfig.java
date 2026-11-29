package cl.relay.support;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

/** No test calls the real Claude API. */
@Configuration
@Profile("test")
class FakeAiConfig {

    @Bean
    @Primary
    FakeAiClient fakeAiClient() {
        return new FakeAiClient();
    }
}
