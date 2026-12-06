package vn.vietroute.auth.repo.custom;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import org.springframework.stereotype.Repository;
import vn.vietroute.auth.entity.User;
import vn.vietroute.common.base.BaseRepository;

/**
 * SQL ghi batch theo tập; caller sở hữu transaction/connection và quyền nghiệp vụ.
 */
@Repository
public class UserCustomRepo {

    public void insertDefaults(Connection connection, List<User> accounts) throws SQLException {
        if (accounts.isEmpty()) return;
        boolean oracle = BaseRepository.isOracle(connection);
        String userSql = oracle
            ? """
              INSERT INTO auth_users(username, display_name, email, password_hash, email_verified_at, active,
                  activation_pending, must_change_password, bootstrap_scope_pending)
              SELECT ?, ?, ?, ?, CURRENT_TIMESTAMP, TRUE, FALSE, FALSE, TRUE
              FROM DUAL
              WHERE NOT EXISTS (SELECT 1 FROM auth_users WHERE username = ?)
              """
            : """
              INSERT INTO auth_users(username, display_name, email, password_hash, email_verified_at, active,
                  activation_pending, must_change_password, bootstrap_scope_pending)
              VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, TRUE, FALSE, FALSE, TRUE)
              ON CONFLICT DO NOTHING
              """;
        try (PreparedStatement insert = connection.prepareStatement(userSql)) {
            for (User account : accounts) {
                insert.setString(1, account.getUsername());
                insert.setString(2, account.getDisplayName());
                insert.setString(3, account.getEmail());
                insert.setString(4, account.getPasswordHash());
                if (oracle) insert.setString(5, account.getUsername());
                insert.addBatch();
            }
            insert.executeBatch();
        }
        String roleSql = oracle
            ? """
              INSERT INTO auth_user_roles(user_id, role_code)
              SELECT u.id, ?
              FROM auth_users u
              WHERE u.username = ? AND u.bootstrap_scope_pending
                  AND NOT EXISTS (
                      SELECT 1 FROM auth_user_roles ur
                      WHERE ur.user_id = u.id AND ur.role_code = ? AND ur.scope_id = 0
                  )
              """
            : """
              INSERT INTO auth_user_roles(user_id, role_code)
              SELECT id, ?
              FROM auth_users
              WHERE username = ? AND bootstrap_scope_pending
              ON CONFLICT DO NOTHING
              """;
        try (PreparedStatement insert = connection.prepareStatement(roleSql)) {
            for (User account : accounts) {
                String role = account.getRoles().iterator().next();
                insert.setString(1, role);
                insert.setString(2, account.getUsername());
                if (oracle) insert.setString(3, role);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    /**
     * Chỉ account vừa init mới nhận scope mặc định một lần; không tự khôi phục mapping đã bị quản trị thu hồi.
     */
    public void assignInitialScopes(Connection connection, JsonNode accounts) throws SQLException {
        if (BaseRepository.isOracle(connection)) {
            assignInitialScopesOracle(connection, accounts);
            return;
        }
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                INSERT INTO auth_user_roles(user_id, role_code, scope_id)
                SELECT u.id, ur.role_code, c.scope_id
                FROM JSONB_TO_RECORDSET(?::JSONB) x(username TEXT, role TEXT, "carrierCode" TEXT, "driverCode" TEXT)
                JOIN auth_users u ON u.username = x.username
                JOIN auth_user_roles ur ON ur.user_id = u.id AND ur.scope_id = 0
                    AND ur.role_code = x.role
                JOIN carriers c ON c.code = x."carrierCode"
                WHERE u.bootstrap_scope_pending AND (x."driverCode" IS NULL OR EXISTS (
                    SELECT 1 FROM carrier_drivers d WHERE d.carrier_id=c.id AND d.code=x."driverCode"
                        AND (d.user_id IS NULL OR d.user_id=u.id)
                ))
                ON CONFLICT DO NOTHING
                """
            )
        ) {
            query.setString(1, accounts.toString());
            query.executeUpdate();
        }
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                UPDATE carrier_drivers d
                SET user_id = u.id, updated_at = CURRENT_TIMESTAMP, updated_by = 0, version = d.version + 1
                FROM JSONB_TO_RECORDSET(?::JSONB) x(username TEXT, "carrierCode" TEXT, "driverCode" TEXT)
                JOIN auth_users u ON u.username = x.username
                JOIN carriers c ON c.code = x."carrierCode"
                WHERE u.bootstrap_scope_pending
                    AND d.carrier_id = c.id
                    AND d.code = x."driverCode"
                    AND d.user_id IS NULL
                """
            )
        ) {
            query.setString(1, accounts.toString());
            query.executeUpdate();
        }
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                UPDATE auth_users
                SET bootstrap_scope_pending = FALSE
                WHERE bootstrap_scope_pending
                    AND (username IN (
                        SELECT x.username FROM JSONB_TO_RECORDSET(?::JSONB)
                            x(username TEXT, "carrierCode" TEXT)
                        WHERE x."carrierCode" IS NULL
                    ) OR EXISTS (
                        SELECT 1
                        FROM auth_user_roles ur
                        WHERE ur.user_id = auth_users.id AND ur.scope_id > 0
                    ))
                """
            )
        ) {
            query.setString(1, accounts.toString());
            query.executeUpdate();
        }
    }

    private void assignInitialScopesOracle(Connection connection, JsonNode accounts) throws SQLException {
        try (
            PreparedStatement insertScope = connection.prepareStatement(
                """
                INSERT INTO auth_user_roles(user_id, role_code, scope_id)
                SELECT u.id, ur.role_code, c.scope_id
                FROM auth_users u
                JOIN auth_user_roles ur ON ur.user_id = u.id AND ur.scope_id = 0 AND ur.role_code = ?
                JOIN carriers c ON c.code = ?
                WHERE u.username = ? AND u.bootstrap_scope_pending
                    AND (? IS NULL OR EXISTS (
                        SELECT 1 FROM carrier_drivers d
                        WHERE d.carrier_id = c.id AND d.code = ? AND (d.user_id IS NULL OR d.user_id = u.id)
                    ))
                    AND NOT EXISTS (
                        SELECT 1 FROM auth_user_roles existing
                        WHERE existing.user_id = u.id AND existing.role_code = ur.role_code AND existing.scope_id = c.scope_id
                    )
                """
            );
            PreparedStatement linkDriver = connection.prepareStatement(
                """
                UPDATE carrier_drivers d
                SET user_id = (SELECT u.id FROM auth_users u WHERE u.username = ? AND u.bootstrap_scope_pending),
                    updated_at = CURRENT_TIMESTAMP, updated_by = 0, version = d.version + 1
                WHERE d.carrier_id = (SELECT c.id FROM carriers c WHERE c.code = ?)
                    AND d.code = ?
                    AND d.user_id IS NULL
                    AND EXISTS (SELECT 1 FROM auth_users u WHERE u.username = ? AND u.bootstrap_scope_pending)
                """
            );
            PreparedStatement clearCustomer = connection.prepareStatement(
                "UPDATE auth_users SET bootstrap_scope_pending = FALSE WHERE username = ? AND bootstrap_scope_pending"
            )
        ) {
            for (JsonNode item : accounts) {
                String username = item.path("username").asText();
                String role = item.path("role").asText();
                String carrierCode = item.hasNonNull("carrierCode") ? item.path("carrierCode").asText() : null;
                String driverCode = item.hasNonNull("driverCode") ? item.path("driverCode").asText() : null;
                if (carrierCode != null) {
                    insertScope.setString(1, role);
                    insertScope.setString(2, carrierCode);
                    insertScope.setString(3, username);
                    insertScope.setString(4, driverCode);
                    insertScope.setString(5, driverCode);
                    insertScope.addBatch();
                    if (driverCode != null) {
                        linkDriver.setString(1, username);
                        linkDriver.setString(2, carrierCode);
                        linkDriver.setString(3, driverCode);
                        linkDriver.setString(4, username);
                        linkDriver.addBatch();
                    }
                } else {
                    clearCustomer.setString(1, username);
                    clearCustomer.addBatch();
                }
            }
            insertScope.executeBatch();
            linkDriver.executeBatch();
            clearCustomer.executeBatch();
        }
        try (
            PreparedStatement clearScoped = connection.prepareStatement(
                """
                UPDATE auth_users
                SET bootstrap_scope_pending = FALSE
                WHERE bootstrap_scope_pending
                    AND EXISTS (
                        SELECT 1
                        FROM auth_user_roles ur
                        WHERE ur.user_id = auth_users.id AND ur.scope_id > 0
                    )
                """
            )
        ) {
            clearScoped.executeUpdate();
        }
    }
}
