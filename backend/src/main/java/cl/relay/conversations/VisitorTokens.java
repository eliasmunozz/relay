package cl.relay.conversations;

import cl.relay.tenancy.TenantContext;
import cl.relay.users.SecureTokens;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Visitor tokens: the widget's credential, sent in a header (REST) or in the STOMP CONNECT frame, never in a URL. They
 * expire after 30 days without use; each use renews them (at most once an hour, to avoid a write per request).
 */
@Service
public class VisitorTokens {

    public static final Duration VALIDITY = Duration.ofDays(30);

    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;

    VisitorTokens(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * The visitor of a token, if it exists, has not expired and its channel is still enabled. Binds the token's
     * organization itself, so it runs outside a transaction.
     */
    public Optional<VisitorSession> authenticate(String token) {
        if (token == null || token.isBlank() || token.length() > 200) {
            return Optional.empty();
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("VisitorTokens binds its own connection: call it outside a transaction");
        }
        String hash = SecureTokens.hash(token);
        UUID organizationId = jdbc.sql("SELECT visitor_token_organization(?)")
                .param(hash)
                .query(UUID.class)
                .optional()
                .orElse(null);
        if (organizationId == null) {
            return Optional.empty();
        }
        return TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    Optional<VisitorSession> session = jdbc.sql("""
                            SELECT t.id, t.contact_id, t.channel_id
                            FROM visitor_token t JOIN channel c ON c.id = t.channel_id
                            WHERE t.token_hash = ? AND t.expires_at > now() AND c.enabled
                            """)
                            .param(hash)
                            .query((rs, row) -> new VisitorSession(
                                    organizationId,
                                    rs.getObject("channel_id", UUID.class),
                                    rs.getObject("contact_id", UUID.class),
                                    rs.getObject("id", UUID.class)))
                            .optional();
                    session.ifPresent(found -> jdbc.sql("""
                            UPDATE visitor_token SET expires_at = now() + make_interval(days => ?)
                            WHERE id = ? AND expires_at < now() + make_interval(days => ?) - interval '1 hour'
                            """)
                            .params((int) VALIDITY.toDays(), found.tokenId(), (int) VALIDITY.toDays())
                            .update());
                    return session;
                }));
    }

    record Issued(UUID id, String token) {}

    /** A new token for a contact in a channel; runs in the caller's transaction, with the organization bound. */
    Issued issue(UUID organizationId, UUID contactId, UUID channelId) {
        String token = SecureTokens.newToken();
        UUID id = jdbc.sql("""
                        INSERT INTO visitor_token (organization_id, contact_id, channel_id, token_hash, expires_at)
                        VALUES (?, ?, ?, ?, now() + make_interval(days => ?)) RETURNING id
                        """)
                .params(organizationId, contactId, channelId, SecureTokens.hash(token), (int) VALIDITY.toDays())
                .query(UUID.class)
                .single();
        return new Issued(id, token);
    }
}
