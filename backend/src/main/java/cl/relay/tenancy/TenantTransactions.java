package cl.relay.tenancy;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Switches the organization of the transaction in progress, for the few flows that create a tenant's first rows in the
 * same transaction that creates the organization (the connection was taken before the organization existed). The
 * setting is transaction-local: it is gone at commit or rollback.
 */
@Component
public class TenantTransactions {

    private final JdbcClient jdbc;

    TenantTransactions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bindCurrentTransaction(UUID organizationId) {
        jdbc.sql("SELECT set_config('app.organization_id', ?, true)")
                .param(organizationId.toString())
                .query()
                .singleValue();
    }
}
