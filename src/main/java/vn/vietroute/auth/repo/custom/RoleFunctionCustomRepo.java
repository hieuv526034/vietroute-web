package vn.vietroute.auth.repo.custom;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import vn.vietroute.common.base.BaseRepository;

/**
 * SQL ghi batch theo tập; caller sở hữu transaction/connection và quyền nghiệp vụ.
 */
@Repository
public class RoleFunctionCustomRepo {

    /**
     * Hai statement theo tập; kiểm mã tồn tại kể cả khi tập rỗng, FK và transaction bảo vệ cạnh tranh.
     */
    public void replace(Connection connection, String role, Set<String> functions, long actor) throws SQLException {
        if (BaseRepository.isOracle(connection)) {
            replaceOracle(connection, role, functions, actor);
            return;
        }
        Array codes = connection.createArrayOf("text", functions.toArray(String[]::new));
        try {
            try (
                PreparedStatement query = connection.prepareStatement(
                    "DELETE FROM auth_role_functions WHERE role_code=? AND NOT(function_code=ANY(?))"
                )
            ) {
                query.setString(1, role);
                query.setArray(2, codes);
                query.executeUpdate();
            }
            try (
                PreparedStatement query = connection.prepareStatement(
                    """
                    INSERT INTO auth_role_functions(role_code, function_code, created_by, updated_by)
                    SELECT ?, code, ?, ?
                    FROM UNNEST(?::TEXT []) code
                    ON CONFLICT DO NOTHING
                    """
                )
            ) {
                query.setString(1, role);
                query.setLong(2, actor);
                query.setLong(3, actor);
                query.setArray(4, codes);
                query.executeUpdate();
            }
        } finally {
            codes.free();
        }
    }

    private void replaceOracle(Connection connection, String role, Set<String> functions, long actor)
        throws SQLException {
        if (functions.isEmpty()) {
            try (
                PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM auth_role_functions WHERE role_code = ?"
                )
            ) {
                delete.setString(1, role);
                delete.executeUpdate();
            }
            return;
        }
        String placeholders = functions
            .stream()
            .map(ignored -> "?")
            .collect(Collectors.joining(", "));
        try (
            PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM auth_role_functions WHERE role_code = ? AND function_code NOT IN (" + placeholders + ")"
            )
        ) {
            delete.setString(1, role);
            int index = 2;
            for (String code : functions) {
                delete.setString(index++, code);
            }
            delete.executeUpdate();
        }
        try (
            PreparedStatement insert = connection.prepareStatement(
                """
                INSERT INTO auth_role_functions(role_code, function_code, created_by, updated_by)
                SELECT ?, ?, ?, ?
                FROM DUAL
                WHERE NOT EXISTS (
                    SELECT 1 FROM auth_role_functions WHERE role_code = ? AND function_code = ?
                )
                """
            )
        ) {
            for (String code : functions) {
                insert.setString(1, role);
                insert.setString(2, code);
                insert.setLong(3, actor);
                insert.setLong(4, actor);
                insert.setString(5, role);
                insert.setString(6, code);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    /**
     * Endpoint function đổi thì snapshot gán role cũ cũng hết hạn; một UPDATE cho toàn bộ role liên quan.
     */
    public void touchRoles(Connection connection, String function, long actor) throws SQLException {
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                UPDATE auth_roles r
                SET version = version + 1, updated_at = CURRENT_TIMESTAMP, updated_by = ?
                WHERE EXISTS (
                    SELECT 1
                    FROM auth_role_functions rf
                    WHERE rf.role_code = r.code AND rf.function_code = ?
                )
                """
            )
        ) {
            query.setLong(1, actor);
            query.setString(2, function);
            query.executeUpdate();
        }
    }
}
