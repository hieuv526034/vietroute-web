package vn.vietroute.auth.repo.custom;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import vn.vietroute.auth.dto.FunctionDTO;
import vn.vietroute.common.base.BaseRepository;

/**
 * SQL ghi batch theo tập; caller sở hữu transaction/connection và quyền nghiệp vụ.
 */
@Repository
public class FunctionResourceCustomRepo {

    /**
     * Caller giữ khóa Function; xóa phần bỏ và batch upsert phần chọn, giữ nhãn menu đã cấu hình.
     */
    public void replace(Connection connection, String code, List<FunctionDTO> selected, long actor)
        throws SQLException {
        if (BaseRepository.isOracle(connection)) {
            replaceOracle(connection, code, selected, actor);
            return;
        }
        Array targets = connection.createArrayOf(
            "text",
            selected
                .stream()
                .map(FunctionDTO::getTarget)
                .toArray(String[]::new)
        );
        try (
            PreparedStatement query = connection.prepareStatement(
                "DELETE FROM auth_function_resources WHERE function_code=? AND NOT(target=ANY(?))"
            )
        ) {
            query.setString(1, code);
            query.setArray(2, targets);
            query.executeUpdate();
        } finally {
            targets.free();
        }
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                INSERT INTO auth_function_resources(function_code, kind, target, http_method, path_template,
                    handler, description, name_vi, name_en, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (function_code, kind, target)
                DO UPDATE
                SET http_method = EXCLUDED.http_method,
                    path_template = EXCLUDED.path_template,
                    handler = EXCLUDED.handler,
                    name_vi = CASE
                        WHEN auth_function_resources.name_vi = auth_function_resources.handler
                            THEN EXCLUDED.name_vi
                        ELSE auth_function_resources.name_vi
                    END,
                    name_en = CASE
                        WHEN auth_function_resources.name_en = auth_function_resources.handler
                            THEN EXCLUDED.name_en
                        ELSE auth_function_resources.name_en
                    END,
                    description = EXCLUDED.description,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = CURRENT_TIMESTAMP,
                    version = auth_function_resources.version + 1
                """
            )
        ) {
            for (FunctionDTO item : selected) {
                query.setString(1, code);
                query.setString(2, item.getKind());
                query.setString(3, item.getTarget());
                query.setString(4, item.getHttpMethod());
                query.setString(5, item.getPathTemplate());
                query.setString(6, item.getHandler());
                query.setString(7, item.getDescription());
                query.setString(8, item.getDescription());
                query.setString(9, item.getDescription());
                query.setLong(10, actor);
                query.setLong(11, actor);
                query.addBatch();
            }
            query.executeBatch();
        }
    }

    private void replaceOracle(Connection connection, String code, List<FunctionDTO> selected, long actor)
        throws SQLException {
        if (selected.isEmpty()) {
            try (
                PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM auth_function_resources WHERE function_code = ?"
                )
            ) {
                delete.setString(1, code);
                delete.executeUpdate();
            }
            return;
        }
        String placeholders = selected
            .stream()
            .map(ignored -> "?")
            .collect(Collectors.joining(", "));
        try (
            PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM auth_function_resources WHERE function_code = ? AND target NOT IN (" + placeholders + ")"
            )
        ) {
            delete.setString(1, code);
            int index = 2;
            for (FunctionDTO item : selected) {
                delete.setString(index++, item.getTarget());
            }
            delete.executeUpdate();
        }
        try (
            PreparedStatement merge = connection.prepareStatement(
                """
                MERGE INTO auth_function_resources dst
                USING (
                    SELECT ? AS function_code, ? AS kind, ? AS target, ? AS http_method, ? AS path_template,
                        ? AS handler, ? AS description, ? AS name_vi, ? AS name_en, ? AS actor_id
                    FROM DUAL
                ) src
                ON (dst.function_code = src.function_code AND dst.kind = src.kind AND dst.target = src.target)
                WHEN MATCHED THEN UPDATE SET
                    dst.http_method = src.http_method,
                    dst.path_template = src.path_template,
                    dst.handler = src.handler,
                    dst.name_vi = CASE WHEN dst.name_vi = dst.handler THEN src.name_vi ELSE dst.name_vi END,
                    dst.name_en = CASE WHEN dst.name_en = dst.handler THEN src.name_en ELSE dst.name_en END,
                    dst.description = src.description,
                    dst.updated_by = src.actor_id,
                    dst.updated_at = CURRENT_TIMESTAMP,
                    dst.version = dst.version + 1
                WHEN NOT MATCHED THEN INSERT (
                    function_code, kind, target, http_method, path_template, handler, description,
                    name_vi, name_en, created_by, updated_by
                ) VALUES (
                    src.function_code, src.kind, src.target, src.http_method, src.path_template, src.handler,
                    src.description, src.name_vi, src.name_en, src.actor_id, src.actor_id
                )
                """
            )
        ) {
            for (FunctionDTO item : selected) {
                merge.setString(1, code);
                merge.setString(2, item.getKind());
                merge.setString(3, item.getTarget());
                merge.setString(4, item.getHttpMethod());
                merge.setString(5, item.getPathTemplate());
                merge.setString(6, item.getHandler());
                merge.setString(7, item.getDescription());
                merge.setString(8, item.getDescription());
                merge.setString(9, item.getDescription());
                merge.setLong(10, actor);
                merge.addBatch();
            }
            merge.executeBatch();
        }
    }
}
