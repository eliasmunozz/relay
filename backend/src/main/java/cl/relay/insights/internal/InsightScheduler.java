package cl.relay.insights.internal;

import cl.relay.ai.AiService;
import cl.relay.insights.ConversationAnalyzer;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every few minutes, analyzes a batch of closed conversations of each organization that has AI enabled. */
@Component
@ConditionalOnBooleanProperty(name = "relay.insights.scheduler-enabled", matchIfMissing = true)
class InsightScheduler {

    private static final Logger log = LoggerFactory.getLogger(InsightScheduler.class);

    private final AiService ai;
    private final ConversationAnalyzer analyzer;
    private final int batchSize;

    InsightScheduler(
            AiService ai, ConversationAnalyzer analyzer, @Value("${relay.insights.batch-size}") int batchSize) {
        this.ai = ai;
        this.analyzer = analyzer;
        this.batchSize = batchSize;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "${relay.insights.every}")
    void run() {
        for (UUID organization : ai.enabledOrganizations()) {
            try {
                ConversationAnalyzer.Run run = analyzer.analyzePending(organization, batchSize);
                if (run.analyzed() > 0 || run.failed() > 0) {
                    log.info(
                            "Insights for {}: {} analyzed, {} failed, {} pending",
                            organization,
                            run.analyzed(),
                            run.failed(),
                            run.pending());
                }
            } catch (RuntimeException e) {
                log.warn("Insights run failed for {}", organization, e);
            }
        }
    }
}
