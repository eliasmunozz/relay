package cl.relay.ai;

import cl.relay.ai.AiUnavailableException.Reason;
import cl.relay.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The only way the app calls the model: checks the organization's settings and its monthly limit before the call,
 * and records the tokens after it in a transaction of its own (kept even if the caller rolls back). Usage is counted
 * by calendar month in UTC.
 */
@Service
public class AiService {

    /** Limit for an organization the platform admin has not configured yet. */
    public static final int DEFAULT_MONTHLY_TOKEN_LIMIT = 2_000_000;

    private final AiClient client;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final TransactionTemplate ownTx;
    private final Clock clock;
    private final String fastModel;
    private final String smartModel;

    AiService(
            AiClient client,
            JdbcClient jdbc,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${relay.ai.model.fast}") String fastModel,
            @Value("${relay.ai.model.smart}") String smartModel) {
        this.client = client;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.ownTx = new TransactionTemplate(transactionManager);
        this.ownTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
        this.fastModel = fastModel;
        this.smartModel = smartModel;
    }

    public AiStatus status(UUID organizationId) {
        return TenantContext.callAs(
                organizationId,
                () -> tx.execute(status -> {
                    record Settings(boolean enabled, int limit) {}
                    Settings settings = jdbc.sql("SELECT enabled, monthly_token_limit FROM ai_settings")
                            .query((rs, row) ->
                                    new Settings(rs.getBoolean("enabled"), rs.getInt("monthly_token_limit")))
                            .optional()
                            .orElse(new Settings(false, DEFAULT_MONTHLY_TOKEN_LIMIT));
                    long used = jdbc.sql("""
                            SELECT coalesce(sum(input_tokens + output_tokens), 0) FROM ai_usage WHERE created_at >= ?
                            """)
                            .param(Timestamp.from(monthStart()))
                            .query(Long.class)
                            .single();
                    return new AiStatus(client.configured(), settings.enabled(), settings.limit(), used);
                }));
    }

    /** Organizations that may use AI now (enabled and active), for jobs that run without an organization bound. */
    public List<UUID> enabledOrganizations() {
        return jdbc.sql("SELECT ai_enabled_organizations()").query(UUID.class).list();
    }

    /** Set by the platform admin. */
    public AiStatus configure(UUID organizationId, boolean enabled, int monthlyTokenLimit) {
        TenantContext.runAs(
                organizationId,
                () -> tx.executeWithoutResult(status -> jdbc.sql("""
                        INSERT INTO ai_settings (organization_id, enabled, monthly_token_limit) VALUES (?, ?, ?)
                        ON CONFLICT (organization_id) DO UPDATE
                        SET enabled = EXCLUDED.enabled, monthly_token_limit = EXCLUDED.monthly_token_limit,
                            updated_at = now()
                        """)
                        .params(organizationId, enabled, monthlyTokenLimit)
                        .update()));
        return status(organizationId);
    }

    /**
     * Calls the model for the organization.
     *
     * @throws AiUnavailableException when there is no key, AI is off for it, its limit is spent or the API fails
     */
    public AiResult complete(UUID organizationId, AiPurpose purpose, AiRequest request) {
        AiStatus status = status(organizationId);
        if (!status.configured()) {
            throw new AiUnavailableException(Reason.NOT_CONFIGURED, "No API key is configured");
        }
        if (!status.enabled()) {
            throw new AiUnavailableException(Reason.DISABLED, "AI is not enabled for this organization");
        }
        if (status.usedThisMonth() >= status.monthlyTokenLimit()) {
            throw new AiUnavailableException(Reason.LIMIT_REACHED, "The monthly token limit is spent");
        }
        String model = request.tier() == AiModelTier.FAST ? fastModel : smartModel;
        AiResult result = client.send(model, request);
        TenantContext.runAs(
                organizationId,
                () -> ownTx.executeWithoutResult(s -> jdbc.sql("""
                        INSERT INTO ai_usage (organization_id, purpose, model, input_tokens, output_tokens)
                        VALUES (?, ?, ?, ?, ?)
                        """)
                        .params(
                                organizationId,
                                purpose.name(),
                                result.model(),
                                result.inputTokens(),
                                result.outputTokens())
                        .update()));
        return result;
    }

    private java.time.Instant monthStart() {
        return YearMonth.now(clock.withZone(ZoneOffset.UTC))
                .atDay(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
    }
}
