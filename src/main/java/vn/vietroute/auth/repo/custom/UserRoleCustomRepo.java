package vn.vietroute.auth.repo.custom;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.vietroute.auth.dto.request.UserRequest;
import vn.vietroute.auth.repo.UserRoleRepo;
import vn.vietroute.common.base.BaseRepository;

/**
 * Ghi dữ liệu theo lô trên connection của giao dịch nghiệp vụ.
 */
@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class UserRoleCustomRepo {

    private final UserRoleRepo mappings;

    public void replaceRoles(Connection connection, long id, Set<String> roles, long version, long actor)
        throws SQLException {
        mappings.prepareRoles(id, roles, version, actor);
        if (BaseRepository.isOracle(connection)) {
            replaceRolesOracle(connection, id, roles, actor);
            return;
        }
        Array codes = connection.createArrayOf("text", roles.toArray(String[]::new));
        try {
            try (
                PreparedStatement query = connection.prepareStatement(
                    """
                    UPDATE auth_user_roles ur
                    SET version = version + 1, updated_at = CURRENT_TIMESTAMP, updated_by = ?
                    WHERE ur.user_id = ? AND ur.scope_id > 0
                        AND EXISTS (
                            SELECT 1
                            FROM auth_user_roles affected
                            WHERE affected.user_id = ur.user_id AND affected.scope_id = ur.scope_id
                                AND NOT (affected.role_code = ANY(?))
                        )
                    """
                )
            ) {
                query.setLong(1, actor);
                query.setLong(2, id);
                query.setArray(3, codes);
                query.executeUpdate();
            }
            try (
                PreparedStatement query = connection.prepareStatement(
                    "DELETE FROM auth_user_roles WHERE user_id=? AND scope_id=0 AND NOT(role_code=ANY(?))"
                )
            ) {
                query.setLong(1, id);
                query.setArray(2, codes);
                query.executeUpdate();
            }
            try (
                PreparedStatement query = connection.prepareStatement(
                    """
                    INSERT INTO auth_user_roles(user_id, role_code, created_by, updated_by)
                    SELECT ?, code, ?, ?
                    FROM UNNEST(?::TEXT []) code
                    ON CONFLICT DO NOTHING
                    """
                )
            ) {
                query.setLong(1, id);
                query.setLong(2, actor);
                query.setLong(3, actor);
                query.setArray(4, codes);
                query.executeUpdate();
            }
        } finally {
            codes.free();
        }
    }

    private void replaceRolesOracle(Connection connection, long id, Set<String> roles, long actor) throws SQLException {
        if (roles.isEmpty()) {
            try (
                PreparedStatement bump = connection.prepareStatement(
                    "UPDATE auth_user_roles SET version = version + 1, updated_at = CURRENT_TIMESTAMP, updated_by = ? WHERE user_id = ? AND scope_id > 0"
                );
                PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM auth_user_roles WHERE user_id = ? AND scope_id = 0"
                )
            ) {
                bump.setLong(1, actor);
                bump.setLong(2, id);
                bump.executeUpdate();
                delete.setLong(1, id);
                delete.executeUpdate();
            }
            return;
        }
        String placeholders = roles
            .stream()
            .map(ignored -> "?")
            .collect(Collectors.joining(", "));
        try (
            PreparedStatement bump = connection.prepareStatement(
                """
                UPDATE auth_user_roles ur
                SET version = version + 1, updated_at = CURRENT_TIMESTAMP, updated_by = ?
                WHERE ur.user_id = ? AND ur.scope_id > 0
                    AND EXISTS (
                        SELECT 1
                        FROM auth_user_roles affected
                        WHERE affected.user_id = ur.user_id AND affected.scope_id = ur.scope_id
                            AND affected.role_code NOT IN (""" +
                    placeholders +
                    """
                                )
                        )
                    """
            )
        ) {
            bump.setLong(1, actor);
            bump.setLong(2, id);
            int idx = 3;
            for (String code : roles) bump.setString(idx++, code);
            bump.executeUpdate();
        }
        try (
            PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM auth_user_roles WHERE user_id = ? AND scope_id = 0 AND role_code NOT IN (" +
                    placeholders +
                    ")"
            )
        ) {
            delete.setLong(1, id);
            int idx = 2;
            for (String code : roles) delete.setString(idx++, code);
            delete.executeUpdate();
        }
        try (
            PreparedStatement insert = connection.prepareStatement(
                """
                INSERT INTO auth_user_roles(user_id, role_code, created_by, updated_by)
                SELECT ?, ?, ?, ?
                FROM DUAL
                WHERE NOT EXISTS (
                    SELECT 1 FROM auth_user_roles WHERE user_id = ? AND role_code = ? AND scope_id = 0
                )
                """
            )
        ) {
            for (String code : roles) {
                insert.setLong(1, id);
                insert.setString(2, code);
                insert.setLong(3, actor);
                insert.setLong(4, actor);
                insert.setLong(5, id);
                insert.setString(6, code);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    public void assign(Connection connection, long scope, long user, UserRequest body, long actor) throws SQLException {
        long version = mappings.prepareMembership(scope, user, body.getVersion(), actor);
        if (BaseRepository.isOracle(connection)) {
            try (
                PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM auth_user_roles WHERE user_id = ? AND scope_id = ?"
                )
            ) {
                delete.setLong(1, user);
                delete.setLong(2, scope);
                delete.executeUpdate();
            }
            if (!body.getRoles().isEmpty()) {
                try (
                    PreparedStatement insert = connection.prepareStatement(
                        """
                        INSERT INTO auth_user_roles(user_id, role_code, scope_id, active, version, created_by, updated_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """
                    )
                ) {
                    for (String role : body.getRoles()) {
                        insert.setLong(1, user);
                        insert.setString(2, role);
                        insert.setLong(3, scope);
                        insert.setBoolean(4, Boolean.TRUE.equals(body.getActive()));
                        insert.setLong(5, version + 1);
                        insert.setLong(6, actor);
                        insert.setLong(7, actor);
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
            }
            return;
        }
        Array codes = connection.createArrayOf("text", body.getRoles().toArray(String[]::new));
        try {
            try (
                PreparedStatement query = connection.prepareStatement(
                    "DELETE FROM auth_user_roles WHERE user_id=? AND scope_id=?"
                )
            ) {
                query.setLong(1, user);
                query.setLong(2, scope);
                query.executeUpdate();
            }
            try (
                PreparedStatement query = connection.prepareStatement(
                    """
                    INSERT INTO auth_user_roles(user_id, role_code, scope_id, active, version, created_by,
                        updated_by)
                    SELECT ?, code, ?, ?, ?, ?, ?
                    FROM UNNEST(?::TEXT []) code
                    """
                )
            ) {
                query.setLong(1, user);
                query.setLong(2, scope);
                query.setBoolean(3, Boolean.TRUE.equals(body.getActive()));
                query.setLong(4, version + 1);
                query.setLong(5, actor);
                query.setLong(6, actor);
                query.setArray(7, codes);
                query.executeUpdate();
            }
        } finally {
            codes.free();
        }
    }
}
