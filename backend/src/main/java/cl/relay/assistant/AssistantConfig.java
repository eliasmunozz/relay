package cl.relay.assistant;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
class AssistantConfig {

    /**
     * Where the assistant's replies run: each one on its own virtual thread, after the visitor's message committed.
     * The test profile defines the same bean name in SyncAssistantExecutorConfig, so tests can wait for replies.
     */
    @Bean(name = "assistantExecutor", destroyMethod = "close")
    @Profile("!test")
    ExecutorService assistantExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
