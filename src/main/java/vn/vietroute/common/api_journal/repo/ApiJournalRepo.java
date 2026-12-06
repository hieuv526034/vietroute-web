package vn.vietroute.common.api_journal.repo;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Repository;
import vn.vietroute.auth.repo.custom.AccessChangeCustomRepo;
import vn.vietroute.common.api_journal.dto.response.ApiJournalDetail;
import vn.vietroute.common.api_journal.dto.response.ApiJournalEntry;
import vn.vietroute.common.api_journal.dto.search.ApiJournalSearch;
import vn.vietroute.common.base.BaseRepository;
import vn.vietroute.common.base.PageResponse;
import vn.vietroute.common.jdbc.JdbcConnectionFactory;

/**
 * JDBC thuần, chỉ lưu projection đã lọc; mọi giá trị bind, SQL không gắn schema cố định.
 */
@Repository
public class ApiJournalRepo {

    private final JdbcConnectionFactory database;

    private final ObjectMapper mapper;

    public ApiJournalRepo(@Qualifier("journalConnections") JdbcConnectionFactory database, ObjectMapper mapper) {
        this.database = database;
        this.mapper = mapper;
    }

    private static final String FILTER_PG = """
    WHERE recorded_at >= CURRENT_TIMESTAMP - (? * INTERVAL '1 minute')
      AND (? = '' OR trace_id = ?) AND strpos(endpoint, ?) > 0
      AND (? = '' OR method = ?) AND (? = 0 OR http_status = ?)
      AND duration_ms >= ? AND (? = '' OR code = ?) AND (NOT ? OR http_status >= 400)
      AND (? = 0 OR request_user_id = ?)
    """;

    private static final String FILTER_ORACLE = """
    WHERE recorded_at >= CURRENT_TIMESTAMP - NUMTODSINTERVAL(?, 'MINUTE')
      AND (? IS NULL OR trace_id = ?) AND (? IS NULL OR INSTR(endpoint, ?) > 0)
      AND (? IS NULL OR method = ?) AND (? = 0 OR http_status = ?)
      AND duration_ms >= ? AND (? IS NULL OR code = ?) AND (NOT ? OR http_status >= 400)
      AND (? = 0 OR request_user_id = ?)
    """;

    private static final String METADATA = """
    id, started_at, instance_id, trace_id, method, endpoint, controller, http_status,
    duration_ms, code, message_key, diagnostic, sql_state, request_user_id,
    (
        SELECT u.username
        FROM auth_users u
        WHERE u.id = api_request_journal.request_user_id
    ) AS request_username
    """;

    /**
     * Insert và schema cùng transaction; chỉ báo thành công khi DB xác nhận commit, không queue RAM.
     */
    public void append(ApiJournalDetail detail) {
        try (Connection connection = database.open()) {
            boolean oracle = BaseRepository.isOracle(connection);
            String sql = oracle
                ? """
                  INSERT INTO api_request_journal(id,started_at,instance_id,trace_id,method,endpoint,controller,
                      http_status,duration_ms,code,message_key,diagnostic,sql_state,replay_path,query_json,
                      request_body,response_body,content_kind,request_user_id)
                  VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                  """
                : """
                  INSERT INTO api_request_journal(id,started_at,instance_id,trace_id,method,endpoint,controller,
                      http_status,duration_ms,code,message_key,diagnostic,sql_state,replay_path,query_json,
                      request_body,response_body,content_kind,request_user_id)
                  VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::JSONB,?,?,?,?)
                  """;
            try (PreparedStatement query = timed(connection, sql)) {
                ApiJournalEntry e = detail.getEntry();
                if (oracle) {
                    query.setBytes(1, BaseRepository.uuidBytes(e.getId()));
                } else {
                    query.setObject(1, e.getId());
                }
                query.setTimestamp(2, Timestamp.from(e.getTimestamp()));
                query.setString(3, detail.getInstanceId());
                query.setString(4, e.getTraceId());
                query.setString(5, e.getMethod());
                query.setString(6, e.getEndpoint());
                query.setString(7, e.getController());
                query.setInt(8, e.getStatus());
                query.setLong(9, e.getDurationMs());
                query.setString(10, e.getCode());
                query.setString(11, e.getMessageKey());
                query.setString(12, e.getDiagnostic());
                query.setString(13, e.getSqlState());
                query.setString(14, detail.getReplayPath());
                query.setString(15, mapper.writeValueAsString(detail.getQuery()));
                query.setString(16, detail.getRequestBody());
                query.setString(17, detail.getResponseBody());
                query.setString(18, detail.getContentKind());
                if (e.getUserId() == null) {
                    query.setNull(19, Types.BIGINT);
                } else {
                    query.setLong(19, e.getUserId());
                }
                query.executeUpdate();
                connection.commit();
            }
        } catch (SQLException exception) {
            throw BaseRepository.translate(exception);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot encode filtered journal query", exception);
        }
    }

    /**
     * Chỉ đọc metadata của trang hiện tại, không tải tất cả snapshot JSON vào RAM để lọc.
     */
    public PageResponse<ApiJournalEntry> page(ApiJournalSearch search, int minutes) {
        try (Connection connection = database.open()) {
            boolean oracle = BaseRepository.isOracle(connection);
            String filter = oracle ? FILTER_ORACLE : FILTER_PG;
            long total;
            try (PreparedStatement query = timed(connection, "SELECT COUNT(*) FROM api_request_journal " + filter)) {
                bind(query, search, minutes, oracle);
                try (ResultSet row = query.executeQuery()) {
                    row.next();
                    total = row.getLong(1);
                }
            }
            ArrayList<ApiJournalEntry> entries = new ArrayList<>();
            String pageSql = oracle
                ? """
                  SELECT %s
                  FROM api_request_journal
                  %s
                  ORDER BY recorded_at DESC, id DESC
                  OFFSET ? ROWS FETCH NEXT ? ROWS ONLY
                  """.formatted(METADATA, filter)
                : """
                  SELECT %s
                  FROM api_request_journal
                  %s
                  ORDER BY recorded_at DESC, id DESC
                  LIMIT ? OFFSET ?
                  """.formatted(METADATA, filter);
            try (PreparedStatement query = timed(connection, pageSql)) {
                int next = bind(query, search, minutes, oracle);
                if (oracle) {
                    query.setLong(next, search.offset());
                    query.setInt(next + 1, search.getSize());
                } else {
                    query.setInt(next, search.getSize());
                    query.setLong(next + 1, search.offset());
                }
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) entries.add(entry(row));
                }
            }
            return PageResponse.of(entries, search, total);
        } catch (SQLException exception) {
            throw BaseRepository.translate(exception);
        }
    }

    public ApiJournalDetail find(UUID id, int minutes) {
        try (Connection connection = database.open()) {
            boolean oracle = BaseRepository.isOracle(connection);
            String sql = oracle
                ? """
                  SELECT %s, replay_path, query_json, request_body, response_body, content_kind
                  FROM api_request_journal
                  WHERE id = ?
                      AND recorded_at >= CURRENT_TIMESTAMP - NUMTODSINTERVAL(?, 'MINUTE')
                  """.formatted(METADATA)
                : """
                  SELECT %s, replay_path, query_json, request_body, response_body, content_kind
                  FROM api_request_journal
                  WHERE id = ?
                      AND recorded_at >= CURRENT_TIMESTAMP - (? * INTERVAL '1 minute')
                  """.formatted(METADATA);
            try (PreparedStatement query = timed(connection, sql)) {
                if (oracle) {
                    query.setBytes(1, BaseRepository.uuidBytes(id));
                } else {
                    query.setObject(1, id);
                }
                query.setInt(2, minutes);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) return null;
                    Map<String, String> params = mapper.readValue(
                        BaseRepository.stringValue(row.getObject("query_json")),
                        mapper.getTypeFactory().constructMapType(Map.class, String.class, String.class)
                    );
                    return new ApiJournalDetail(
                        entry(row),
                        row.getString("instance_id"),
                        row.getString("replay_path"),
                        Map.copyOf(params),
                        BaseRepository.nonNullStringValue(row.getObject("request_body")),
                        BaseRepository.nonNullStringValue(row.getObject("response_body")),
                        row.getString("content_kind")
                    );
                }
            }
        } catch (SQLException exception) {
            throw BaseRepository.translate(exception);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot decode filtered journal query", exception);
        }
    }

    /**
     * Khóa dùng chung toàn DB/schema, mỗi lượt xóa tối đa 500 hết hạn + 500 vượt mục tiêu.
     */
    public void cleanup(int minutes, int capacity) {
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            boolean oracle = BaseRepository.isOracle(connection);
            try {
                if (oracle) {
                    try (
                        PreparedStatement lock = timed(
                            connection,
                            "SELECT version FROM vietroute_schema_history WHERE version = 'common/001_schema.sql' FOR UPDATE NOWAIT"
                        );
                        ResultSet row = lock.executeQuery()
                    ) {
                        if (!row.next()) {
                            connection.rollback();
                            return;
                        }
                    } catch (SQLException busy) {
                        if (busy.getErrorCode() == 54) {
                            connection.rollback();
                            return;
                        }
                        throw busy;
                    }
                    try (
                        PreparedStatement query = timed(
                            connection,
                            """
                            DELETE FROM api_request_journal WHERE id IN (
                                SELECT id FROM (
                                    SELECT id FROM api_request_journal
                                    WHERE recorded_at < CURRENT_TIMESTAMP - NUMTODSINTERVAL(?, 'MINUTE')
                                    ORDER BY recorded_at, id
                                    FETCH FIRST 500 ROWS ONLY
                                )
                            )
                            """
                        )
                    ) {
                        query.setInt(1, minutes);
                        query.executeUpdate();
                    }
                    try (
                        PreparedStatement query = timed(
                            connection,
                            """
                            DELETE FROM api_request_journal WHERE id IN (
                                SELECT id FROM (
                                    SELECT id FROM api_request_journal
                                    ORDER BY recorded_at DESC, id DESC
                                    OFFSET ? ROWS FETCH NEXT 500 ROWS ONLY
                                )
                            )
                            """
                        )
                    ) {
                        query.setInt(1, capacity);
                        query.executeUpdate();
                    }
                } else {
                    try (
                        PreparedStatement lock = timed(connection, "SELECT PG_TRY_ADVISORY_XACT_LOCK(781205615)");
                        ResultSet row = lock.executeQuery()
                    ) {
                        row.next();
                        if (!row.getBoolean(1)) {
                            connection.rollback();
                            return;
                        }
                    }
                    try (
                        PreparedStatement query = timed(
                            connection,
                            """
                            DELETE FROM api_request_journal WHERE id IN (
                                SELECT id FROM api_request_journal
                                WHERE recorded_at < CURRENT_TIMESTAMP - (? * INTERVAL '1 minute')
                                ORDER BY recorded_at,id LIMIT 500)
                            """
                        )
                    ) {
                        query.setInt(1, minutes);
                        query.executeUpdate();
                    }
                    try (
                        PreparedStatement query = timed(
                            connection,
                            """
                            DELETE FROM api_request_journal WHERE id IN (
                                SELECT id FROM api_request_journal ORDER BY recorded_at DESC,id DESC OFFSET ? LIMIT 500)
                            """
                        )
                    ) {
                        query.setInt(1, capacity);
                        query.executeUpdate();
                    }
                }
                AccessChangeCustomRepo.cleanup(connection);
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    exception.addSuppressed(rollback);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw BaseRepository.translate(exception);
        }
    }

    private static PreparedStatement timed(Connection connection, String sql) throws SQLException {
        PreparedStatement query = connection.prepareStatement(sql);
        query.setQueryTimeout(1);
        return query;
    }

    private static int bind(PreparedStatement query, ApiJournalSearch search, int minutes, boolean oracle)
        throws SQLException {
        int i = 1;
        query.setInt(i++, minutes);
        String trace = oracle ? emptyToNull(search.getTraceId()) : search.getTraceId();
        query.setString(i++, trace);
        query.setString(i++, trace);
        if (oracle) {
            String endpoint = emptyToNull(search.getEndpoint());
            query.setString(i++, endpoint);
            query.setString(i++, endpoint);
        } else {
            query.setString(i++, search.getEndpoint());
        }
        String method = oracle ? emptyToNull(search.getMethod()) : search.getMethod();
        query.setString(i++, method);
        query.setString(i++, method);
        query.setInt(i++, search.getStatus());
        query.setInt(i++, search.getStatus());
        query.setLong(i++, search.getMinDurationMs());
        String code = oracle ? emptyToNull(search.getCode()) : search.getCode();
        query.setString(i++, code);
        query.setString(i++, code);
        query.setBoolean(i++, search.isErrorsOnly());
        query.setLong(i++, search.getUserId());
        query.setLong(i++, search.getUserId());
        return i;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static ApiJournalEntry entry(ResultSet row) throws SQLException {
        return new ApiJournalEntry(
            BaseRepository.uuidValue(row.getObject("id")),
            row.getTimestamp("started_at").toInstant(),
            row.getString("trace_id"),
            row.getString("method"),
            row.getString("endpoint"),
            row.getString("controller"),
            row.getInt("http_status"),
            row.getLong("duration_ms"),
            BaseRepository.nonNullStringValue(row.getString("code")),
            BaseRepository.nonNullStringValue(row.getString("message_key")),
            BaseRepository.nonNullStringValue(row.getString("diagnostic")),
            BaseRepository.nonNullStringValue(row.getString("sql_state")),
            BaseRepository.nullableLongValue(row.getObject("request_user_id")),
            row.getString("request_username")
        );
    }
}
