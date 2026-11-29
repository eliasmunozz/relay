package cl.relay.tenancy.internal;

import cl.relay.tenancy.TenantContext;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Sets {@code app.organization_id} and {@code app.user_id}, which the RLS policies read, every time a connection is
 * taken from the pool: inside or outside transactions, from JPA or plain JDBC. The values are overwritten on every
 * checkout (empty when not bound), so a pooled connection never keeps another tenant's or user's id.
 *
 * <p>Relies on the pool handing out connections in auto-commit mode (Hikari's default), so the setting is not rolled
 * back with the first transaction.
 */
class TenantAwareDataSource extends DelegatingDataSource {

    TenantAwareDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return bindOrganization(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return bindOrganization(super.getConnection(username, password));
    }

    private static Connection bindOrganization(Connection connection) throws SQLException {
        String organizationId = TenantContext.current().map(Object::toString).orElse("");
        String userId = TenantContext.currentUser().map(Object::toString).orElse("");
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT set_config('app.organization_id', ?, false), set_config('app.user_id', ?, false)")) {
            statement.setString(1, organizationId);
            statement.setString(2, userId);
            statement.execute();
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }
}
