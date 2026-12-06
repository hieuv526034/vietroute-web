package vn.vietroute.common.base;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import vn.vietroute.common.constant.ErrorCode;
import vn.vietroute.common.exception.BusinessException;
import vn.vietroute.common.jdbc.JdbcConnectionFactory;
import vn.vietroute.common.jdbc.JdbcTransactions;

/** Tiện ích JDBC thuần; callback đọc tự đóng connection, DAO trong transaction nhận connection riêng. */
public abstract class BaseRepository {

    protected final JdbcConnectionFactory connections;

    protected final JdbcTransactions transactions;

    protected final EntityManager entityManager;

    protected BaseRepository(JdbcConnectionFactory connections) {
        this.connections = connections;
        entityManager = null;
        transactions = new JdbcTransactions(connections);
    }

    /** Repo JPA dùng manager và transaction chung; JDBC batch nhận connection từ service. */
    protected BaseRepository(EntityManager manager) {
        connections = null;
        entityManager = manager;
        transactions = null;
    }

    /** Đọc cột từ Map projection không phân biệt chữ hoa/thường giữa PostgreSQL và Oracle. */
    public static Object column(Map<String, Object> row, String name) {
        if (row == null || name == null) return null;
        if (row.containsKey(name)) return row.get(name);
        String upper = name.toUpperCase(Locale.ROOT);
        if (row.containsKey(upper)) return row.get(upper);
        String lower = name.toLowerCase(Locale.ROOT);
        return row.get(lower);
    }

    /** Kiểm tra kết nối hiện tại có đang làm việc trên Oracle hay không. */
    public static boolean isOracle(Connection connection) throws SQLException {
        if (connection == null) return false;
        String product = connection.getMetaData().getDatabaseProductName();
        return product != null && product.toLowerCase(Locale.ROOT).contains("oracle");
    }

    /** Chuyển giá trị projection native, không thực thi hoặc che SQL của Repo. */
    public static long longValue(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    public static Long nullableLongValue(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    public static int intValue(Object value) {
        return value == null ? 0 : ((Number) value).intValue();
    }

    public static Integer nullableIntValue(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }

    public static String stringValue(Object value) {
        if (value == null) return null;
        if (value instanceof String text) return text;
        if (value instanceof Clob clob) {
            try {
                return clob.getSubString(1, (int) clob.length());
            } catch (SQLException exception) {
                throw translate(exception);
            }
        }
        if (value instanceof byte[] bytes) return new String(bytes, StandardCharsets.UTF_8);
        return value.toString();
    }

    /** Chuẩn hóa chuỗi rỗng khi Oracle lưu "" thành NULL ở cột văn bản tùy chọn. */
    public static String nonNullStringValue(Object value) {
        String text = stringValue(value);
        return text == null ? "" : text;
    }

    public static boolean booleanValue(Object value) {
        if (Boolean.TRUE.equals(value)) return true;
        if (value instanceof Number number) return number.intValue() != 0;
        if (value instanceof String text) return "true".equalsIgnoreCase(text) || "1".equals(text);
        return false;
    }

    public static BigDecimal decimalValue(Object value) {
        return value == null || value instanceof BigDecimal ? (BigDecimal) value : new BigDecimal(value.toString());
    }

    public static UUID uuidValue(Object value) {
        if (value == null) return null;
        if (value instanceof UUID uuid) return uuid;
        if (value instanceof byte[] bytes && bytes.length == 16) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            return new UUID(buffer.getLong(), buffer.getLong());
        }
        return UUID.fromString(value.toString());
    }

    public static byte[] uuidBytes(UUID value) {
        if (value == null) return null;
        ByteBuffer buffer = ByteBuffer.allocate(16);
        buffer.putLong(value.getMostSignificantBits());
        buffer.putLong(value.getLeastSignificantBits());
        return buffer.array();
    }

    public static Instant instantValue(Object value) {
        if (value == null) return null;
        if (value instanceof Instant instant) return instant;
        if (value instanceof OffsetDateTime offset) return offset.toInstant();
        if (value instanceof ZonedDateTime zoned) return zoned.toInstant();
        if (value instanceof Timestamp timestamp) return timestamp.toInstant();
        String type = value.getClass().getName();
        if ("oracle.sql.TIMESTAMPTZ".equals(type)) {
            try {
                Object offset = value.getClass().getMethod("offsetDateTimeValue").invoke(value);
                if (offset instanceof OffsetDateTime odt) return odt.toInstant();
            } catch (ReflectiveOperationException error) {
                Instant decoded = decodeOracleTimestamptz(value);
                if (decoded != null) return decoded;
                throw new IllegalStateException("Không đọc được TIMESTAMPTZ từ Oracle", error);
            }
        }
        if ("oracle.sql.TIMESTAMP".equals(type)) {
            try {
                Object ts = value.getClass().getMethod("timestampValue").invoke(value);
                if (ts instanceof Timestamp timestamp) return timestamp.toInstant();
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Không đọc được TIMESTAMP từ Oracle", error);
            }
        }
        return Instant.parse(value.toString());
    }

    /** Giải mã trực tiếp 11 byte UTC đầu của oracle.sql.TIMESTAMPTZ khi vùng múi giờ không có trong orai18n. */
    private static Instant decodeOracleTimestamptz(Object value) {
        try {
            byte[] bytes = (byte[]) value.getClass().getMethod("toBytes").invoke(value);
            if (bytes == null || bytes.length < 11) return null;
            int year = ((bytes[0] & 0xFF) - 100) * 100 + ((bytes[1] & 0xFF) - 100);
            int month = bytes[2] & 0xFF;
            int day = bytes[3] & 0xFF;
            int hour = (bytes[4] & 0xFF) - 1;
            int minute = (bytes[5] & 0xFF) - 1;
            int second = (bytes[6] & 0xFF) - 1;
            int nanos =
                ((bytes[7] & 0xFF) << 24) | ((bytes[8] & 0xFF) << 16) | ((bytes[9] & 0xFF) << 8) | (bytes[10] & 0xFF);
            return LocalDateTime.of(year, month, day, hour, minute, second, nanos).toInstant(ZoneOffset.UTC);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T apply(Connection connection) throws SQLException;
    }

    /** Callback độc lập dùng cùng transaction với schema; dùng chung luồng commit/rollback, không dựa vào close ngầm. */
    protected <T> T read(SqlWork<T> work) {
        return transactions.execute(work);
    }

    public static BusinessException translate(SQLException error) {
        // SQLState chuẩn; hỗ trợ cả PostgreSQL (23505) và Oracle ORA-00001 (23000 / code 1).
        boolean conflict =
            "23505".equals(error.getSQLState()) || ("23000".equals(error.getSQLState()) && error.getErrorCode() == 1);
        BusinessException translated = new BusinessException(
            conflict ? ErrorCode.CONFLICT : ErrorCode.DATABASE_UNAVAILABLE
        );
        // Giữ nguyên nhân nội bộ để chẩn đoán SQLState; không đưa message/SQL/parameter ra HTTP.
        translated.initCause(error);
        return translated;
    }
}
