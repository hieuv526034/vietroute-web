package vn.vietroute.common.jdbc.dialect;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.dialect.OracleDialect;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import vn.vietroute.common.constant.ApplicationConstants.Env;
import vn.vietroute.common.constant.ApplicationConstants.Regex;

/** Adapter JDBC Thin cho Oracle 26ai; chọn CURRENT_SCHEMA trong ranh giới transaction của caller. */
public final class OracleJdbcDialect implements JdbcDialect {

    static final OracleJdbcDialect INSTANCE = new OracleJdbcDialect();

    private OracleJdbcDialect() {}

    @Override
    public String vendor() {
        return "oracle";
    }

    @Override
    public String driverClassName() {
        return "oracle.jdbc.OracleDriver";
    }

    @Override
    public String hibernateDialectClassName() {
        return OracleDialect.class.getName();
    }

    /** Oracle nhận timeout socket theo mili giây; không truyền tên thuộc tính riêng của pgJDBC. */
    @Override
    public Properties connectionProperties(
        int connectTimeoutSeconds,
        int socketTimeoutSeconds,
        String applicationName,
        boolean keepAlive
    ) {
        Properties properties = new Properties();
        properties.setProperty("oracle.net.CONNECT_TIMEOUT", Integer.toString(connectTimeoutSeconds * 1000));
        properties.setProperty("oracle.net.OUTBOUND_CONNECT_TIMEOUT", Integer.toString(connectTimeoutSeconds * 1000));
        properties.setProperty("oracle.jdbc.ReadTimeout", Integer.toString(socketTimeoutSeconds * 1000));
        properties.setProperty("v$session.program", applicationName);
        properties.setProperty("oracle.net.keepAlive", Boolean.toString(keepAlive));
        properties.setProperty("oracle.jdbc.timezoneAsRegion", "false");
        return properties;
    }

    /** Chỉ nhận schema thường, viết hoa; không nhận quoted identifier hoặc tài khoản hệ thống. */
    @Override
    public void validateSchema(String name) {
        if (name == null || !name.matches(Regex.ORACLE_SCHEMA) || name.equals("SYS") || name.equals("SYSTEM")) {
            throw new IllegalStateException(
                Env.DB_SCHEMA.key() + " must be a private uppercase Oracle identifier (1-128 characters)"
            );
        }
    }

    /** ALTER SESSION trong Oracle không tự commit transaction hiện hành của caller. */
    @Override
    public void selectSchema(Connection connection, String name) throws SQLException {
        validateSchema(name);
        if (connection == null || connection.getAutoCommit()) {
            throw new SQLException("Chọn schema cần transaction chứa cả truy vấn nghiệp vụ", "25000");
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER SESSION SET CURRENT_SCHEMA = \"" + name + "\" TIME_ZONE = '+00:00'");
        }
    }

    /** Chuyển các toán tử đặc thù PostgreSQL còn lại trong native @Query sang cú pháp Oracle 26ai tương đương. */
    public static StatementInspector statementInspector() {
        return OracleSqlInspector.INSTANCE;
    }

    private static final class OracleSqlInspector implements StatementInspector {

        private static final OracleSqlInspector INSTANCE = new OracleSqlInspector();

        private static final Pattern SEED_LOCK = Pattern.compile(
            "(?i)SELECT\\s+CAST\\(PG_ADVISORY_XACT_LOCK\\([^)]+\\)\\s+AS\\s+TEXT\\)\\s+AS\\s+auth_lock,\\s*CAST\\(PG_ADVISORY_XACT_LOCK\\([^)]+\\)\\s+AS\\s+TEXT\\)\\s+AS\\s+seed_lock"
        );

        private static final Pattern ADVISORY_LOCK = Pattern.compile(
            "(?i)SELECT\\s+CAST\\(PG_ADVISORY_XACT_LOCK\\([^)]+\\)\\s+AS\\s+TEXT\\)"
        );

        private static final Pattern SCHEDULE_LOCK = Pattern.compile(
            "(?i)SELECT\\s+1\\s+FROM\\s*\\(\\s*SELECT\\s+PG_ADVISORY_XACT_LOCK\\(.+?\\)\\s*\\)\\s*guard"
        );

        private static final Pattern NEXTVAL = Pattern.compile(
            "(?i)SELECT\\s+NEXTVAL\\('([^']*?)carrier_scope_ids'\\)"
        );

        private static final Pattern PROPS_VALID = Pattern.compile(
            "(?i)SELECT\\s+CASE\\s+WHEN\\s+([\\w.\"]*?)category_props_valid\\(CAST\\(\\?\\s+AS\\s+JSONB\\),\\s*CAST\\(\\?\\s+AS\\s+JSONB\\)\\)\\s+THEN\\s+1\\s+ELSE\\s+0\\s+END"
        );

        private static final Pattern CAST_JSONB = Pattern.compile("(?i)CAST\\(\\?\\s+AS\\s+JSONB\\)");

        private static final Pattern CAST_TEXT = Pattern.compile("(?i)CAST\\(\\?\\s+AS\\s+TEXT\\)");

        private static final Pattern CAST_BIGINT = Pattern.compile("(?i)CAST\\(\\?\\s+AS\\s+BIGINT\\)");

        private static final Pattern CAST_TIMESTAMPTZ = Pattern.compile("(?i)CAST\\(\\?\\s+AS\\s+TIMESTAMPTZ\\)");

        private static final Pattern JSON_NUMERIC = Pattern.compile(
            "\\(([A-Za-z_][A-Za-z0-9_]*\\.[A-Za-z_][A-Za-z0-9_]*)\\s*->>\\s*'([A-Za-z0-9_]+)'\\)::NUMERIC",
            Pattern.CASE_INSENSITIVE
        );

        private static final Pattern JSON_TEXT = Pattern.compile(
            "([A-Za-z_][A-Za-z0-9_]*\\.[A-Za-z_][A-Za-z0-9_]*)\\s*->>\\s*'([A-Za-z0-9_]+)'"
        );

        private static final Pattern WITH_RECURSIVE = Pattern.compile("(?i)\\bWITH\\s+RECURSIVE\\b");

        private static final Pattern FOR_UPDATE_AND_SHARE = Pattern.compile(
            "(?i)\\bFOR\\s+UPDATE\\s+OF\\s+([A-Za-z_][A-Za-z0-9_]*)\\s+FOR\\s+SHARE\\s+OF\\s+[A-Za-z0-9_,\\s]+"
        );

        private static final Pattern FOR_UPDATE_OF_ALIAS = Pattern.compile(
            "(?i)\\bFOR\\s+UPDATE\\s+OF\\s+([A-Za-z_][A-Za-z0-9_]*)(?!\\s*\\.)"
        );

        private static final Pattern FOR_SHARE_OF = Pattern.compile(
            "(?i)\\bFOR\\s+SHARE\\s+OF\\s+[A-Za-z_][A-Za-z0-9_]*(?:\\s*,\\s*[A-Za-z_][A-Za-z0-9_]*)*"
        );

        private static final Pattern FOR_SHARE = Pattern.compile("(?i)\\bFOR\\s+SHARE\\b");

        @Override
        public String inspect(String sql) {
            if (sql == null || sql.isEmpty()) return sql;
            String out = sql;
            if (SEED_LOCK.matcher(out).find()) {
                return "SELECT TO_CHAR(id) AS auth_lock, TO_CHAR(id) AS seed_lock FROM auth_users WHERE id = 0 FOR UPDATE";
            }
            if (ADVISORY_LOCK.matcher(out).find()) {
                return "SELECT TO_CHAR(id) FROM auth_users WHERE id = 0 FOR UPDATE";
            }
            if (SCHEDULE_LOCK.matcher(out).find()) {
                return "SELECT 1 FROM auth_users WHERE id = 0 FOR UPDATE";
            }
            Matcher nextval = NEXTVAL.matcher(out);
            if (nextval.find()) {
                return "SELECT " + nextval.group(1) + "carrier_scope_ids.NEXTVAL FROM DUAL";
            }
            Matcher propsValid = PROPS_VALID.matcher(out);
            if (propsValid.find()) {
                return (
                    "SELECT CASE WHEN " +
                    propsValid.group(1) +
                    "category_props_valid(JSON(?), ?) = 1 THEN 1 ELSE 0 END FROM DUAL"
                );
            }
            out = CAST_JSONB.matcher(out).replaceAll("JSON(?)");
            out = CAST_TEXT.matcher(out).replaceAll("CAST(? AS VARCHAR2(4000))");
            out = CAST_BIGINT.matcher(out).replaceAll("CAST(? AS NUMBER(19))");
            out = CAST_TIMESTAMPTZ.matcher(out).replaceAll("CAST(? AS TIMESTAMP WITH TIME ZONE)");
            out = JSON_NUMERIC.matcher(out).replaceAll("JSON_VALUE($1, '\\$.$2' RETURNING NUMBER)");
            out = JSON_TEXT.matcher(out).replaceAll("JSON_VALUE($1, '\\$.$2')");
            out = WITH_RECURSIVE.matcher(out).replaceAll("WITH");
            out = FOR_UPDATE_AND_SHARE.matcher(out).replaceAll("FOR UPDATE OF $1.id");
            out = FOR_UPDATE_OF_ALIAS.matcher(out).replaceAll("FOR UPDATE OF $1.id");
            out = FOR_SHARE_OF.matcher(out).replaceAll("");
            out = FOR_SHARE.matcher(out).replaceAll("");
            return out;
        }
    }
}
