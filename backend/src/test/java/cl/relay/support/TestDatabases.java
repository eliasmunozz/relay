package cl.relay.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

/**
 * Creates the database of this test JVM before any test runs. Surefire runs test classes in several JVMs (forks), each
 * against its own database {@code <TEST_DB_NAME>_<fork>} (see application-test.properties), so they never clean each
 * other's schema. The database gets the same grants as the ones created by {@code dev/initdb}: the app connects as
 * {@code app}, Flyway migrates as {@code admin}.
 *
 * <p>Registered in {@code META-INF/services/org.junit.platform.launcher.LauncherSessionListener}.
 */
public class TestDatabases implements LauncherSessionListener {

    private static final Pattern SAFE_NAME = Pattern.compile("[a-z0-9_]{1,63}");
    /** "Already exists", or the catalog's unique index when two JVMs create it at the same instant. */
    private static final Set<String> ALREADY_CREATED = Set.of("42P04", "23505");

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        String name = databaseName();
        if (!SAFE_NAME.matcher(name).matches()) {
            throw new IllegalStateException("Unexpected test database name: " + name);
        }
        try {
            if (create(name)) {
                grant(name);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not prepare test database " + name, e);
        }
    }

    /** Same rule as {@code spring.datasource.url} in application-test.properties. */
    static String databaseName() {
        String base = env("TEST_DB_NAME", "relay_test");
        return base + "_" + System.getProperty("test.fork", "1");
    }

    /** @return whether the database was created now (false if it already existed) */
    private static boolean create(String name) throws SQLException {
        try (Connection connection = connect("postgres");
                PreparedStatement exists = connection.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            exists.setString(1, name);
            try (ResultSet rs = exists.executeQuery()) {
                if (rs.next()) {
                    return false;
                }
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE DATABASE " + name + " OWNER admin");
                return true;
            } catch (SQLException e) {
                if (ALREADY_CREATED.contains(e.getSQLState())) {
                    return false; // another run created it meanwhile
                }
                throw e;
            }
        }
    }

    private static void grant(String name) throws SQLException {
        try (Connection connection = connect(name);
                Statement statement = connection.createStatement()) {
            statement.execute("GRANT CONNECT ON DATABASE " + name + " TO app");
            statement.execute("GRANT USAGE ON SCHEMA public TO app");
            statement.execute("ALTER DEFAULT PRIVILEGES FOR ROLE admin IN SCHEMA public "
                    + "GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO app");
            statement.execute(
                    "ALTER DEFAULT PRIVILEGES FOR ROLE admin IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO app");
        }
    }

    private static Connection connect(String database) throws SQLException {
        String url = "jdbc:postgresql://" + env("DB_HOST", "localhost") + ":" + env("DB_PORT", "5434") + "/" + database;
        return DriverManager.getConnection(url, "admin", "admin");
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
