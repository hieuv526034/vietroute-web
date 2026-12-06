package vn.vietroute.auth.repo;

import static vn.vietroute.common.base.BaseRepository.booleanValue;
import static vn.vietroute.common.base.BaseRepository.column;
import static vn.vietroute.common.base.BaseRepository.instantValue;
import static vn.vietroute.common.base.BaseRepository.intValue;
import static vn.vietroute.common.base.BaseRepository.longValue;
import static vn.vietroute.common.base.BaseRepository.stringValue;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.vietroute.auth.dto.UserDTO;
import vn.vietroute.auth.dto.search.UserSearch;
import vn.vietroute.auth.entity.User;
import vn.vietroute.common.base.PageResponse;
import vn.vietroute.common.constant.ApplicationConstants.SystemActor;
import vn.vietroute.common.constant.ErrorCode;
import vn.vietroute.common.exception.BusinessException;

/** SQL native của User; transaction ghi do Service/Initializer sở hữu. */
public interface UserRepo extends JpaRepository<User, Long> {
    @Query(
        value = """
        SELECT u.id, u.username, u.display_name, u.email, u.email_verified_at, u.activation_pending,
            u.active, u.must_change_password, u.token_version, u.version, u.created_at, u.updated_at, u.created_by,
            u.updated_by
        FROM {h-schema}auth_users u
        WHERE u.id = :id AND NOT u.deleted
        """,
        nativeQuery = true
    )
    Map<String, Object> sessionRow(@Param("id") Long id);

    @Query(
        value = """
        SELECT r.code
        FROM {h-schema}auth_user_roles ur
        JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted
        WHERE ur.user_id = :id AND ur.scope_id = 0 AND ur.active
        ORDER BY r.code
        """,
        nativeQuery = true
    )
    List<String> userRoleCodes(@Param("id") long id);

    @Query(
        value = """
        SELECT DISTINCT fr.target
        FROM {h-schema}auth_user_roles ur
        JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted
        JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
        JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
        JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
        WHERE ur.user_id = :id AND ur.scope_id = 0 AND ur.active
        ORDER BY fr.target
        """,
        nativeQuery = true
    )
    List<String> userResourceTargets(@Param("id") long id);

    @Query(
        value = """
        SELECT DISTINCT fr.target
        FROM {h-schema}auth_user_roles ur
        JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted AND r.all_scopes
        JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
        JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
        JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
        WHERE ur.user_id = :id AND ur.scope_id = 0 AND ur.active
        ORDER BY fr.target
        """,
        nativeQuery = true
    )
    List<String> userGlobalTargets(@Param("id") long id);

    /** Projection phiên đăng nhập chỉ đọc cột được phép, không lấy password hash. */
    @Transactional(readOnly = true)
    default User load(Long id) {
        Map<String, Object> row = sessionRow(id);
        return row == null || row.isEmpty() ? null : hydrate(row);
    }

    @Query(
        value = """
        SELECT u.id, u.username, u.display_name, u.email, u.email_verified_at, u.activation_pending,
            u.password_hash, u.active, u.must_change_password, u.failed_login_attempts, u.locked_until,
            u.token_version, u.version, u.created_at, u.updated_at, u.created_by, u.updated_by
        FROM {h-schema}auth_users u
        WHERE u.username = :username AND NOT u.deleted
        """,
        nativeQuery = true
    )
    Map<String, Object> byUsername(@Param("username") String username);

    @Query(
        value = """
        SELECT u.id, u.username, u.display_name, u.email, u.email_verified_at, u.activation_pending,
            u.password_hash, u.active, u.must_change_password, u.failed_login_attempts, u.locked_until,
            u.token_version, u.version, u.created_at, u.updated_at, u.created_by, u.updated_by
        FROM {h-schema}auth_users u
        WHERE u.username = :username AND NOT u.deleted
        FOR UPDATE OF u
        """,
        nativeQuery = true
    )
    Map<String, Object> byUsernameLocked(@Param("username") String username);

    @Query(
        value = """
        SELECT u.id, u.username, u.display_name, u.email, u.email_verified_at, u.activation_pending,
            u.password_hash, u.active, u.must_change_password, u.failed_login_attempts, u.locked_until,
            u.token_version, u.version, u.created_at, u.updated_at, u.created_by, u.updated_by
        FROM {h-schema}auth_users u
        WHERE u.id = :id AND NOT u.deleted
        """,
        nativeQuery = true
    )
    Map<String, Object> accountRow(@Param("id") Long id);

    @Query(
        value = """
        SELECT u.id, u.username, u.display_name, u.email, u.email_verified_at, u.activation_pending,
            u.password_hash, u.active, u.must_change_password, u.failed_login_attempts, u.locked_until,
            u.token_version, u.version, u.created_at, u.updated_at, u.created_by, u.updated_by
        FROM {h-schema}auth_users u
        WHERE u.id = :id AND NOT u.deleted
        FOR UPDATE OF u
        """,
        nativeQuery = true
    )
    Map<String, Object> accountLockedRow(@Param("id") Long id);

    @Transactional(propagation = Propagation.MANDATORY)
    default User findByUsername(String username, boolean lock) {
        Map<String, Object> row = lock ? byUsernameLocked(username) : byUsername(username);
        return row == null || row.isEmpty() ? null : hydrate(row);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    default User load(Long id, boolean lock) {
        Map<String, Object> row = lock ? accountLockedRow(id) : accountRow(id);
        return row == null || row.isEmpty() ? null : hydrate(row);
    }

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET failed_login_attempts = :attempts, locked_until = :lockedUntil, updated_at = CURRENT_TIMESTAMP, updated_by =
            :systemActor, version = version + 1
        WHERE id = :id
        """,
        nativeQuery = true
    )
    int recordFailureRow(
        @Param("id") long id,
        @Param("attempts") int attempts,
        @Param("lockedUntil") Instant lockedUntil,
        @Param("systemActor") long actor
    );

    @Transactional(propagation = Propagation.MANDATORY)
    default void recordFailure(long id, int attempts, Instant lockedUntil) {
        recordFailureRow(id, attempts, lockedUntil, SystemActor.ID);
    }

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET failed_login_attempts = 0, locked_until = NULL, updated_at = CURRENT_TIMESTAMP, updated_by = :systemActor,
            version = version + 1
        WHERE id = :id AND NOT deleted
        """,
        nativeQuery = true
    )
    int completeLoginUpdate(@Param("id") long id, @Param("systemActor") long actor);

    @Transactional(propagation = Propagation.MANDATORY)
    default User completeLogin(long id) {
        int updated = completeLoginUpdate(id, SystemActor.ID);
        if (updated != 1) throw new BusinessException(ErrorCode.DATABASE_UNAVAILABLE);
        Map<String, Object> row = accountRow(id);
        if (row == null || row.isEmpty()) throw new BusinessException(ErrorCode.DATABASE_UNAVAILABLE);
        return hydrate(row);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    default void resetFailures(long id) {
        recordFailureRow(id, 0, null, SystemActor.ID);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET previous_password_hash_2 = previous_password_hash_1, previous_password_hash_1 = password_hash,
            password_hash = :hash, must_change_password = FALSE, token_version = token_version + 1,
            failed_login_attempts = 0, locked_until = NULL, updated_by = :actor, updated_at = CURRENT_TIMESTAMP,
            version = version + 1
        WHERE id = :id
        """,
        nativeQuery = true
    )
    int changePassword(@Param("id") long id, @Param("hash") String hash, @Param("actor") long actor);

    @Query(
        value = """
        SELECT previous_password_hash_1 AS hash
        FROM {h-schema}auth_users
        WHERE id = :userId AND previous_password_hash_1 IS NOT NULL
        UNION ALL
        SELECT previous_password_hash_2 AS hash
        FROM {h-schema}auth_users
        WHERE id = :userId AND previous_password_hash_2 IS NOT NULL
        """,
        nativeQuery = true
    )
    List<String> previousPasswords(@Param("userId") long userId);

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET token_version = token_version + 1, updated_by = :id, updated_at = CURRENT_TIMESTAMP, version = version + 1
        WHERE id = :id
        """,
        nativeQuery = true
    )
    int revokeTokens(@Param("id") long id);

    @Query(
        value = """
        SELECT u.id, u.username, u.display_name, u.email, u.email_verified_at, u.updated_by, u.active,
            u.activation_pending, u.must_change_password, u.locked_until, u.version, u.created_at, u.updated_at
        FROM {h-schema}auth_users u
        WHERE NOT u.deleted AND u.id <> :systemId
            AND LOWER(u.username) LIKE :usernamePrefix ESCAPE '!'
            AND (CAST(:roleCode AS VARCHAR(24)) IS NULL OR EXISTS (
                SELECT 1
                FROM {h-schema}auth_user_roles ur
                WHERE ur.user_id = u.id AND ur.scope_id = 0 AND ur.role_code = :roleCode
            ))
            AND (CAST(:active AS BOOLEAN) IS NULL OR u.active = :active)
        ORDER BY u.username, u.id
        OFFSET :offset ROWS FETCH NEXT :pageSize ROWS ONLY
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> searchRows(
        @Param("systemId") long systemId,
        @Param("usernamePrefix") String usernamePrefix,
        @Param("roleCode") String roleCode,
        @Param("active") Boolean active,
        @Param("pageSize") int size,
        @Param("offset") long offset
    );

    @Query(
        value = """
        SELECT user_id, role_code
        FROM {h-schema}auth_user_roles
        WHERE scope_id = 0 AND user_id IN (:ids)
        ORDER BY user_id, role_code
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> globalRoleRows(@Param("ids") List<Long> ids);

    @Query(
        value = """
        SELECT COUNT(*)
        FROM {h-schema}auth_users u
        WHERE NOT u.deleted AND u.id <> :systemId
            AND LOWER(u.username) LIKE :usernamePrefix ESCAPE '!'
            AND (CAST(:roleCode AS VARCHAR(24)) IS NULL OR EXISTS (
                SELECT 1
                FROM {h-schema}auth_user_roles ur
                WHERE ur.user_id = u.id AND ur.scope_id = 0 AND ur.role_code = :roleCode
            ))
            AND (CAST(:active AS BOOLEAN) IS NULL OR u.active = :active)
        """,
        nativeQuery = true
    )
    long searchCount(
        @Param("systemId") long systemId,
        @Param("usernamePrefix") String usernamePrefix,
        @Param("roleCode") String roleCode,
        @Param("active") Boolean active
    );

    /** Một count và một trang, role lấy theo tập trong SQL. */
    @Transactional(readOnly = true)
    default PageResponse<UserDTO> search(UserSearch page) {
        String username =
            page.getUsername().toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        String role = page.getRole() == null || page.getRole().isBlank() ? null : page.getRole();
        long total = searchCount(SystemActor.ID, username, role, page.getActive());
        List<Map<String, Object>> rows = searchRows(
            SystemActor.ID,
            username,
            role,
            page.getActive(),
            page.getSize(),
            page.offset()
        );
        Map<Long, Set<String>> rolesByUser = new LinkedHashMap<>();
        if (!rows.isEmpty()) {
            List<Long> ids = rows
                .stream()
                .map(row -> longValue(column(row, "id")))
                .toList();
            for (Map<String, Object> roleRow : globalRoleRows(ids)) {
                rolesByUser
                    .computeIfAbsent(longValue(column(roleRow, "user_id")), ignored -> new LinkedHashSet<>())
                    .add(stringValue(column(roleRow, "role_code")));
            }
        }
        List<UserDTO> content = rows
            .stream()
            .map(row -> summary(row, rolesByUser.getOrDefault(longValue(column(row, "id")), Set.of())))
            .toList();
        return PageResponse.of(content, page, total);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT u.* FROM {h-schema}auth_users u WHERE u.id = :id FOR UPDATE ", nativeQuery = true)
    User lock(@Param("id") long id);

    @Query(value = "SELECT COUNT(*) FROM {h-schema}auth_users WHERE username = :name ", nativeQuery = true)
    long countUsername(@Param("name") String username);

    default boolean existsUsername(String username) {
        return countUsername(username) > 0;
    }

    @Query(
        value = "SELECT COUNT(*) FROM {h-schema}auth_users WHERE email = :email AND NOT deleted ",
        nativeQuery = true
    )
    long countEmail(@Param("email") String email);

    default boolean existsEmail(String email) {
        return countEmail(email) > 0;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT CAST(PG_ADVISORY_XACT_LOCK(781205611) AS TEXT) ", nativeQuery = true)
    String lockBootstrap();

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT id FROM {h-schema}auth_users WHERE username = :username FOR UPDATE ", nativeQuery = true)
    Long bootstrapId(@Param("username") String username);

    @Transactional(propagation = Propagation.MANDATORY)
    default long insertBootstrap(String username, String email, String hash, long actor) {
        Instant now = Instant.now();
        User admin = User.builder()
            .username(username)
            .passwordHash(hash)
            .displayName("Quản trị viên")
            .email(email)
            .emailVerifiedAt(now)
            .active(true)
            .activationPending(false)
            .mustChangePassword(false)
            .createdAt(now)
            .updatedAt(now)
            .createdBy(actor)
            .updatedBy(actor)
            .build();
        return saveAndFlush(admin).getId();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET email = :email, email_verified_at = CASE
            WHEN (email <> :email OR (email IS NULL AND CAST(:email AS VARCHAR(254)) IS NOT NULL)
                OR (email IS NOT NULL AND CAST(:email AS VARCHAR(254)) IS NULL))
                OR email_verified_at IS NULL THEN CURRENT_TIMESTAMP
            ELSE email_verified_at
        END, active = TRUE, deleted = FALSE, activation_pending = FALSE, must_change_password = FALSE,
            token_version = token_version + 1, version = version + 1,
            updated_at = CURRENT_TIMESTAMP, updated_by = :actor
        WHERE id = :id
            AND ((email <> :email OR (email IS NULL AND CAST(:email AS VARCHAR(254)) IS NOT NULL)
                OR (email IS NOT NULL AND CAST(:email AS VARCHAR(254)) IS NULL))
                OR email_verified_at IS NULL OR NOT active OR deleted
                OR activation_pending OR must_change_password)
        """,
        nativeQuery = true
    )
    int repairBootstrap(@Param("id") long id, @Param("email") String email, @Param("actor") long actor);

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        INSERT INTO {h-schema}auth_user_roles(user_id, role_code, created_by, updated_by)
        SELECT :id, :role, :actor, :actor
        WHERE NOT EXISTS (
            SELECT 1
            FROM {h-schema}auth_user_roles existing
            WHERE existing.user_id = :id AND existing.role_code = :role AND existing.scope_id = 0
        )
        """,
        nativeQuery = true
    )
    int assignBootstrap(@Param("id") long id, @Param("role") String role, @Param("actor") long actor);

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET token_version = token_version + 1, version = version + 1,
            updated_at = CURRENT_TIMESTAMP, updated_by = :actor
        WHERE id = :id
        """,
        nativeQuery = true
    )
    int revokeBootstrapTokens(@Param("id") long id, @Param("actor") long actor);

    @Query(value = "SELECT username FROM {h-schema}auth_users WHERE username IN (:names) ", nativeQuery = true)
    Set<String> existingUsernames(@Param("names") Set<String> names);

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET deleted = TRUE, active = FALSE, updated_by = :actor, updated_at = CURRENT_TIMESTAMP, version = version + 1
        WHERE id = :id
        """,
        nativeQuery = true
    )
    int softDelete(@Param("id") long id, @Param("actor") long actor);

    private User hydrate(Map<String, Object> result) {
        long userId = longValue(column(result, "id"));
        return User.builder()
            .id(userId)
            .username(stringValue(column(result, "username")))
            .displayName(stringValue(column(result, "display_name")))
            .email(stringValue(column(result, "email")))
            .emailVerifiedAt(instant(result, "email_verified_at"))
            .activationPending(booleanValue(column(result, "activation_pending")))
            .passwordHash(stringValue(column(result, "password_hash")))
            .active(booleanValue(column(result, "active")))
            .mustChangePassword(booleanValue(column(result, "must_change_password")))
            .failedLoginAttempts(intValue(column(result, "failed_login_attempts")))
            .lockedUntil(instant(result, "locked_until"))
            .tokenVersion(longValue(column(result, "token_version")))
            .version(longValue(column(result, "version")))
            .createdAt(instant(result, "created_at"))
            .updatedAt(instant(result, "updated_at"))
            .createdBy(longValue(column(result, "created_by")))
            .updatedBy(longValue(column(result, "updated_by")))
            .roles(Set.copyOf(userRoleCodes(userId)))
            .targets(Set.copyOf(userResourceTargets(userId)))
            .globalTargets(Set.copyOf(userGlobalTargets(userId)))
            .build();
    }

    private static Instant instant(Map<String, Object> row, String key) {
        return instantValue(column(row, key));
    }

    static Set<String> strings(Map<String, Object> row, String columnName) {
        Object value = column(row, columnName);
        if (value == null) return Set.of();
        if (value instanceof String[] array) return Set.copyOf(Arrays.asList(array));
        if (value instanceof Collection<?> collection) {
            Set<String> set = new LinkedHashSet<>();
            for (Object item : collection) {
                if (item != null) set.add(item.toString());
            }
            return Set.copyOf(set);
        }
        String text = stringValue(value);
        if (text == null || text.isEmpty()) return Set.of();
        return Set.copyOf(Arrays.asList(text.split(",")));
    }

    private static UserDTO summary(Map<String, Object> row, Set<String> roles) {
        UserDTO dto = new UserDTO();
        dto.setId(longValue(column(row, "id")));
        dto.setUsername(stringValue(column(row, "username")));
        dto.setDisplayName(stringValue(column(row, "display_name")));
        dto.setEmail(stringValue(column(row, "email")));
        dto.setActive(booleanValue(column(row, "active")));
        dto.setMustChangePassword(booleanValue(column(row, "must_change_password")));
        dto.setActivationPending(booleanValue(column(row, "activation_pending")));
        dto.setEmailVerifiedAt(instantValue(column(row, "email_verified_at")));
        dto.setEmailVerificationRequired(false);
        dto.setCreatedAt(instantValue(column(row, "created_at")));
        dto.setRoles(roles == null || roles.isEmpty() ? Set.of() : Set.copyOf(roles));
        dto.setVersion(longValue(column(row, "version")));
        dto.setUpdatedAt(instantValue(column(row, "updated_at")));
        dto.setUpdatedBy(longValue(column(row, "updated_by")));
        return dto;
    }
}
