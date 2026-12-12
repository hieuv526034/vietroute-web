package vn.vietroute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.zaxxer.hikari.HikariDataSource;
import java.io.InputStream;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import vn.vietroute.common.base.PageRequest;
import vn.vietroute.common.config.RootConfig;
import vn.vietroute.common.config.application.AppSettings;
import vn.vietroute.common.config.database.DatabaseConfig;
import vn.vietroute.common.config.database.DatabaseSettings;
import vn.vietroute.common.constant.ApplicationConstants.DatabaseProperties;
import vn.vietroute.common.jdbc.JdbcSchema;
import vn.vietroute.common.jdbc.dialect.JdbcDialect;

/** Kiểm tra cấu hình lỗi dừng sớm và pool tạo lười; không truy cập database thật. */
class ConfigurationTest {

    @Test
    void unsupportedDatabaseFailsBeforePoolWithoutLeakingConnectionDetails() {
        for (String url : new String[] {
            "jdbc:oracle:thin:private-user/private-password@private-host:1521/private-service",
            "jdbc:mysql://private-host/private-database?password=private-password",
        }) {
            var error = assertThrows(IllegalStateException.class, () ->
                new DatabaseSettings(Map.of("VIETROUTE_DB_URL", url)::get, false)
            );
            assertFalse(error.getMessage().contains("private-"));
            assertTrue(error.getMessage().contains("VIETROUTE_DB_URL"));
            if (url.startsWith("jdbc:oracle:")) {
                assertFalse(error.getMessage().contains("private-password"));
            }
        }
    }

    @Test
    void databaseProfilesDeclareBlankPasswordAndEnvironmentOverridesIt() throws Exception {
        for (String vendor : new String[] { "postgresql", "oracle" }) {
            Properties profile = new Properties();
            try (
                InputStream input = ConfigurationTest.class.getResourceAsStream("/database/" + vendor + ".properties")
            ) {
                profile.load(input);
            }
            assertTrue(profile.containsKey(DatabaseProperties.PASSWORD));
            assertEquals("", profile.getProperty(DatabaseProperties.PASSWORD));
            assertEquals("", new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", vendor)::get, false).getPassword());
            assertEquals(
                "unit-test-only",
                new DatabaseSettings(
                    Map.of("VIETROUTE_DB_VENDOR", vendor, "VIETROUTE_DB_PASSWORD", "unit-test-only")::get,
                    false
                ).getPassword()
            );
            assertEquals(
                "",
                new DatabaseSettings(
                    Map.of("VIETROUTE_DB_VENDOR", vendor, "VIETROUTE_DB_PASSWORD", "")::get,
                    false
                ).getPassword()
            );
        }
    }

    @Test
    void vendorProfilesHaveSeparateDefaultsAndPreserveUrlOnlyConfiguration() {
        DatabaseSettings configuredDefault = new DatabaseSettings(Map.<String, String>of()::get, false);
        assertEquals("oracle", configuredDefault.getDialect().vendor());
        assertEquals("jdbc:oracle:thin:@//localhost:1521/PDB_VIETROUTE", configuredDefault.getUrl());
        assertEquals("VIETROUTE_APP", configuredDefault.getUsername());
        assertEquals("VIETROUTE_APP", configuredDefault.getSchema());

        DatabaseSettings postgresql = new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", "postgresql")::get, false);
        assertEquals("postgresql", postgresql.getDialect().vendor());
        assertEquals("jdbc:postgresql://14.225.222.90:5432/hieuboy?sslmode=disable", postgresql.getUrl());
        assertEquals("huanpham", postgresql.getUsername());
        assertEquals("vietroute", postgresql.getSchema());
        assertEquals("org.hibernate.dialect.PostgreSQLDialect", postgresql.getDialect().hibernateDialectClassName());

        DatabaseSettings oracle = new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", "oracle")::get, false);
        assertEquals("jdbc:oracle:thin:@//localhost:1521/PDB_VIETROUTE", oracle.getUrl());
        assertEquals("VIETROUTE_APP", oracle.getUsername());
        assertEquals("VIETROUTE_APP", oracle.getSchema());
        assertEquals("org.hibernate.dialect.OracleDialect", oracle.getDialect().hibernateDialectClassName());

        DatabaseSettings urlOnly = new DatabaseSettings(
            Map.of("VIETROUTE_DB_URL", "jdbc:oracle:thin:@//127.0.0.1:1/isolated_pdb")::get,
            false
        );
        assertEquals("oracle", urlOnly.getDialect().vendor());
        assertEquals("VIETROUTE_APP", urlOnly.getSchema());
    }

    @Test
    void explicitVendorAndUrlMustAgreeWithoutEchoingInvalidValues() {
        for (String vendor : new String[] { "", "postgres", "ORACLE", "../private-profile" }) {
            IllegalStateException error = assertThrows(IllegalStateException.class, () ->
                new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", vendor)::get, false)
            );
            assertTrue(error.getMessage().contains("VIETROUTE_DB_VENDOR"));
            assertFalse(error.getMessage().contains("private-profile"));
        }
        for (String vendor : new String[] { "oracle", "postgresql" }) {
            String url = vendor.equals("oracle")
                ? "jdbc:postgresql://private-host/private-database"
                : "jdbc:oracle:thin:@//private-host:1521/private-service";
            IllegalStateException error = assertThrows(IllegalStateException.class, () ->
                new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", vendor, "VIETROUTE_DB_URL", url)::get, false)
            );
            assertTrue(error.getMessage().contains("VIETROUTE_DB_VENDOR"));
            assertFalse(error.getMessage().contains("private-"));
        }
    }

    @Test
    void oracleSchemaAndProductionCredentialsAreValidatedSeparatelyFromPostgresql() {
        for (String schema : new String[] {
            "",
            "vietroute",
            "SYS",
            "SYSTEM",
            "A;DROP USER X",
            "A\"B",
            "A".repeat(129),
        }) {
            assertThrows(IllegalStateException.class, () ->
                new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", "oracle", "VIETROUTE_DB_SCHEMA", schema)::get, false)
            );
        }
        assertThrows(IllegalStateException.class, () ->
            new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", "oracle")::get, true)
        );
        DatabaseSettings settings = new DatabaseSettings(
            Map.of(
                "VIETROUTE_DB_VENDOR",
                "oracle",
                "VIETROUTE_DB_URL",
                "jdbc:oracle:thin:@//127.0.0.1:1/isolated_pdb",
                "VIETROUTE_DB_USER",
                "TEST_APP",
                "VIETROUTE_DB_PASSWORD",
                "unit-test-only",
                "VIETROUTE_DB_SCHEMA",
                "TEST_APP"
            )::get,
            true
        );
        assertEquals("TEST_APP", settings.getSchema());
    }

    @Test
    void oracleDriverAndLazyPoolUseMillisecondsWithoutOpeningDatabase() throws Exception {
        DatabaseSettings settings = new DatabaseSettings(Map.of("VIETROUTE_DB_VENDOR", "oracle")::get, false);
        JdbcDialect dialect = settings.getDialect();
        Driver driver = (Driver) Class.forName(dialect.driverClassName()).getDeclaredConstructor().newInstance();
        assertTrue(driver.acceptsURL(settings.getUrl()));
        assertFalse(driver.acceptsURL("jdbc:postgresql://127.0.0.1:1/test"));
        Properties business = dialect.connectionProperties(15, 30, "vietroute-web", true);
        Properties journal = dialect.connectionProperties(2, 2, "vietroute-api-journal", false);
        assertEquals("15000", business.getProperty("oracle.net.CONNECT_TIMEOUT"));
        assertEquals("15000", business.getProperty("oracle.net.OUTBOUND_CONNECT_TIMEOUT"));
        assertEquals("30000", business.getProperty("oracle.jdbc.ReadTimeout"));
        assertEquals("true", business.getProperty("oracle.net.keepAlive"));
        assertEquals("2000", journal.getProperty("oracle.jdbc.ReadTimeout"));
        assertEquals("false", journal.getProperty("oracle.net.keepAlive"));
        assertEquals("vietroute-api-journal", journal.getProperty("v$session.program"));
        assertFalse(business.containsKey("socketTimeout"));
        assertFalse(business.containsKey("ApplicationName"));
        business.setProperty("oracle.jdbc.ReadTimeout", "99");
        assertEquals("2000", journal.getProperty("oracle.jdbc.ReadTimeout"));
        try (HikariDataSource pool = new DatabaseConfig().dataSource(settings)) {
            assertNull(pool.getHikariPoolMXBean());
            assertEquals("oracle.jdbc.OracleDriver", pool.getDriverClassName());
            assertEquals("30000", pool.getDataSourceProperties().getProperty("oracle.jdbc.ReadTimeout"));
        }
    }

    @Test
    void oracleSchemaRequiresActiveTransactionAndValidUppercaseIdentifier() {
        for (String enabled : new String[] { "true", "false" }) {
            DatabaseSettings settings = new DatabaseSettings(
                Map.of(
                    "VIETROUTE_DB_VENDOR",
                    "oracle",
                    "VIETROUTE_DB_INIT_ENABLED",
                    enabled,
                    "VIETROUTE_ACCESS_SYNC_ENABLED",
                    enabled,
                    "VIETROUTE_DEFAULT_ACCOUNTS_ENABLED",
                    enabled,
                    "VIETROUTE_BUSINESS_INIT_ENABLED",
                    enabled
                )::get,
                false
            );
            JdbcSchema schema = new DatabaseConfig().jdbcSchema(settings);
            assertEquals("VIETROUTE_APP", schema.name());
            assertTrue(schema.dialect().isOracle());
            assertThrows(SQLException.class, () -> settings.getDialect().selectSchema(null, "TEST_APP"));
        }
    }

    @Test
    void dialectKeepsBusinessAndObservationConnectionOptionsIndependent() {
        var dialect = JdbcDialect.forUrl("jdbc:postgresql://127.0.0.1:1/isolated_test");
        assertEquals("org.postgresql.Driver", dialect.driverClassName());
        var business = dialect.connectionProperties(15, 30, "vietroute-web", true);
        var observation = dialect.connectionProperties(2, 2, "vietroute-api-journal", false);
        assertEquals(15, business.get("connectTimeout"));
        assertEquals(30, business.get("socketTimeout"));
        assertEquals(true, business.get("tcpKeepAlive"));
        assertEquals(2, observation.get("connectTimeout"));
        assertEquals(2, observation.get("socketTimeout"));
        assertEquals("vietroute-api-journal", observation.get("ApplicationName"));
        assertFalse(observation.containsKey("tcpKeepAlive"));
        business.put("socketTimeout", 99);
        assertEquals(2, observation.get("socketTimeout"));
        assertEquals(30, dialect.connectionProperties(15, 30, "vietroute-web", true).get("socketTimeout"));
    }

    @Test
    void bootstrapEmailComesFromConfigurationAndRejectsInvalidValues() {
        assertEquals("hieuv526034@gmail.com", new AppSettings(Map.<String, String>of()::get).getBootstrapEmail());
        assertEquals(
            "owner@example.com",
            new AppSettings(Map.of("VIETROUTE_BOOTSTRAP_ADMIN_EMAIL", "OWNER@example.com")::get).getBootstrapEmail()
        );
        for (String invalid : new String[] { "", "invalid", "a@b\nInjected" }) {
            assertThrows(IllegalStateException.class, () ->
                new AppSettings(Map.of("VIETROUTE_BOOTSTRAP_ADMIN_EMAIL", invalid)::get)
            );
        }
    }

    @Test
    void rejectsUnknownEnvironmentAndProductionPlaceholder() {
        assertThrows(IllegalStateException.class, () -> new AppSettings(Map.of("VIETROUTE_ENV", "prodution")::get));
        assertThrows(IllegalStateException.class, () ->
            new AppSettings(
                Map.of(
                    "VIETROUTE_ENV",
                    "production",
                    "VIETROUTE_JWT_SECRET",
                    "replace_with_at_least_32_random_characters"
                )::get
            )
        );
    }

    @Test
    void productionRequiresExplicitDatabaseCredentialsWithoutEchoingThem() {
        assertThrows(IllegalStateException.class, () -> new DatabaseSettings(Map.<String, String>of()::get, true));
        var error = assertThrows(IllegalStateException.class, () ->
            new DatabaseSettings(
                Map.of(
                    "VIETROUTE_DB_URL",
                    "invalid-secret-url-never-echo",
                    "VIETROUTE_DB_USER",
                    "test-only",
                    "VIETROUTE_DB_PASSWORD",
                    "test-password-never-echo"
                )::get,
                true
            )
        );
        assertFalse(error.getMessage().contains("never-echo"));
        var settings = new DatabaseSettings(
            Map.of(
                "VIETROUTE_DB_URL",
                "jdbc:postgresql://localhost:5432/isolated_test",
                "VIETROUTE_DB_USER",
                "test-only",
                "VIETROUTE_DB_PASSWORD",
                "test-only"
            )::get,
            true
        );
        assertEquals(4, settings.getMaximumPoolSize());
    }

    @Test
    void invalidTimeoutOrPoolSizeCannotSilentlyUseDefaults() {
        for (String invalid : new String[] { "0", "11", "not-a-number", "" }) {
            assertThrows(IllegalStateException.class, () ->
                new DatabaseSettings(Map.of("VIETROUTE_DB_POOL_SIZE", invalid)::get, false)
            );
        }
        assertThrows(IllegalStateException.class, () ->
            new DatabaseSettings(Map.of("VIETROUTE_DB_SOCKET_TIMEOUT_SECONDS", "0")::get, false)
        );
        assertThrows(IllegalStateException.class, () ->
            new DatabaseSettings(Map.of("VIETROUTE_DB_ACQUIRE_TIMEOUT_MS", "999")::get, false)
        );
    }

    @Test
    void poolDoesNotOpenConnectionsUntilApplicationNeedsDatabase() {
        var settings = new DatabaseSettings(
            Map.of(
                "VIETROUTE_DB_URL",
                "jdbc:postgresql://127.0.0.1:1/unreachable_test",
                "VIETROUTE_DB_POOL_SIZE",
                "2"
            )::get,
            false
        );
        HikariDataSource pool = new DatabaseConfig().dataSource(settings);
        try (pool) {
            assertNull(pool.getHikariPoolMXBean(), "Chưa tạo pool runtime hoặc mở kết nối ở bước cấu hình");
            assertEquals(2, pool.getMaximumPoolSize());
            assertEquals(0, pool.getMinimumIdle());
            assertEquals(20000, pool.getConnectionTimeout());
            assertEquals(0, pool.getKeepaliveTime());
            assertEquals(15, pool.getDataSourceProperties().get("connectTimeout"));
            assertEquals(30, pool.getDataSourceProperties().get("socketTimeout"));
        }
        assertTrue(pool.isClosed());
    }

    @Test
    void primitiveNullIsRejectedInsteadOfBecomingPageZero() {
        var json = new RootConfig().objectMapper();
        assertThrows(MismatchedInputException.class, () -> json.readValue("{\"page\":null}", PageRequest.class));
    }

    @Test
    void schemaUsesOneConfigAndRejectsSearchPathOrSqlInjection() {
        var settings = new DatabaseSettings(
            Map.of("VIETROUTE_DB_VENDOR", "postgresql", "VIETROUTE_DB_SCHEMA", "project_2026")::get,
            false
        );
        assertEquals("project_2026", settings.getSchema());
        assertEquals("\"project_2026\"", new JdbcSchema(settings.getSchema()).quoted());
        for (String invalid : new String[] {
            "",
            "public",
            "pg_temp",
            "information_schema",
            "a,b",
            "a;drop schema public",
            "UPPER",
            "a\"b",
            "a".repeat(64),
        }) {
            assertThrows(IllegalStateException.class, () ->
                new DatabaseSettings(
                    Map.of("VIETROUTE_DB_VENDOR", "postgresql", "VIETROUTE_DB_SCHEMA", invalid)::get,
                    false
                )
            );
        }
    }
}
