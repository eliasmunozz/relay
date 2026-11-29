package cl.relay.support;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Replaces the assistant's executor in tests (the production bean exists outside the test profile). */
@Configuration(proxyBeanMethods = false)
@Profile("test")
class SyncAssistantExecutorConfig {

    @Bean(name = "assistantExecutor")
    TestAssistantExecutor assistantExecutor() {
        return new TestAssistantExecutor();
    }
}
