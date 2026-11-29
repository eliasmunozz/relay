package cl.relay.support;

import cl.relay.conversations.AssistantGate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

/** Tests may force the assistant to attend without setting one up; otherwise the real gate decides. */
@Configuration
@Profile("test")
class FakeAssistantConfig {

    @Bean
    @Primary
    FakeAssistantGate fakeAssistantGate(@Qualifier("siteAssistantGate") AssistantGate real) {
        return new FakeAssistantGate(real);
    }
}
