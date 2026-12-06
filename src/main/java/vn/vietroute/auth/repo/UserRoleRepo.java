package vn.vietroute.auth.repo;

import static vn.vietroute.common.base.BaseRepository.booleanValue;
import static vn.vietroute.common.base.BaseRepository.column;
import static vn.vietroute.common.base.BaseRepository.instantValue;
import static vn.vietroute.common.base.BaseRepository.longValue;
import static vn.vietroute.common.base.BaseRepository.stringValue;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.vietroute.auth.dto.RoleDTO;
import vn.vietroute.auth.dto.request.RoleRequest;
import vn.vietroute.auth.dto.search.RoleSearch;
import vn.vietroute.auth.dto.search.UserSearch;
import vn.vietroute.auth.entity.UserRole;
import vn.vietroute.auth.security.UserPrincipal;
import vn.vietroute.common.base.PageResponse;
import vn.vietroute.common.constant.ErrorCode;
import vn.vietroute.common.exception.BusinessException;
import vn.vietroute.common.validation.BusinessRules;

/**
 * SQL native của UserRole; transaction ghi do Service/Initializer sở hữu.
 */
public interface UserRoleRepo extends JpaRepository<UserRole, Long> {
    ObjectMapper JSON = new ObjectMapper();

    TypeReference<Map<String, Long>> VERSION_MAP = new TypeReference<>() {};

    String VISIBLE_PREFIX = """
    EXISTS (
        SELECT 1
        FROM {h-schema}auth_users su
        JOIN {h-schema}carriers security_owner ON security_owner.scope_id = owner.scope_id
            AND security_owner.scope_active
        WHERE su.id = :viewerId AND su.token_version = :viewerVersion AND su.active AND NOT su.deleted
            AND NOT su.activation_pending
            AND NOT su.must_change_password
            AND EXISTS (
            SELECT 1
            FROM {h-schema}auth_user_roles global_role
            JOIN {h-schema}auth_roles r ON r.code = global_role.role_code AND r.active AND NOT r.deleted
            JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
            JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
            JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
            WHERE global_role.user_id = su.id AND global_role.scope_id = 0
                AND global_role.active
                AND fr.target =
    """;

    String VISIBLE_SUFFIX =
        "\n" +
        """
            AND (r.all_scopes
                OR EXISTS (
                SELECT 1
                FROM {h-schema}auth_user_roles scoped_role
                WHERE scoped_role.user_id = su.id AND scoped_role.role_code = r.code
                    AND scoped_role.scope_id = security_owner.scope_id
                    AND scoped_role.active
        ))
        )
        )
        """;

    String VISIBLE = VISIBLE_PREFIX + ":viewTarget" + VISIBLE_SUFFIX;

    String UPDATE_VISIBLE = VISIBLE_PREFIX + ":updateTarget" + VISIBLE_SUFFIX;

    String ASSIGN_VISIBLE = VISIBLE_PREFIX + ":assignTarget" + VISIBLE_SUFFIX;

    @Query(
        value = "SELECT code FROM {h-schema}auth_roles WHERE active AND NOT deleted ORDER BY code FETCH FIRST 2049 ROWS ONLY ",
        nativeQuery = true
    )
    List<String> roleCodes();

    @Transactional(readOnly = true)
    default List<String> roles() {
        List<String> codes = roleCodes();
        if (codes.size() > 2048) throw new BusinessException(ErrorCode.ACCESS_CAPACITY_REACHED, 2048);
        return codes;
    }

    @Query(
        value = "SELECT COUNT(*) FROM {h-schema}auth_roles WHERE code IN (:codes) AND active AND NOT deleted ",
        nativeQuery = true
    )
    long availableRoles(@Param("codes") Set<String> codes);

    /**
     * Kiểm cả tập mã bằng một query; tập rỗng không sinh IN rỗng.
     */
    default void validateMappings(Set<String> roles, Set<String> unused) {
        if (!roles.isEmpty()) BusinessRules.require(availableRoles(roles) == roles.size(), ErrorCode.INVALID_REQUEST);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT CAST(PG_ADVISORY_XACT_LOCK(781205611) AS TEXT) ", nativeQuery = true)
    String lockRoleAssignments();

    @Query(
        value = "SELECT role_code FROM {h-schema}auth_user_roles WHERE user_id = :id AND scope_id = 0 ORDER BY role_code ",
        nativeQuery = true
    )
    Set<String> assignedRoles(@Param("id") long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET version = version + 1, token_version = token_version + 1, updated_at = CURRENT_TIMESTAMP,
            updated_by = :actor
        WHERE id = :id AND version = :version AND NOT deleted
        """,
        nativeQuery = true
    )
    int versionRoles(@Param("id") long id, @Param("version") long version, @Param("actor") long actor);

    @Query(
        value = """
        SELECT id, username, scope_membership_versions, updated_at, updated_by
        FROM {h-schema}auth_users
        WHERE id = :id
        """,
        nativeQuery = true
    )
    Map<String, Object> userVersionRow(@Param("id") long id);

    @Query(
        value = """
        SELECT id, username, scope_membership_versions, updated_at, updated_by
        FROM {h-schema}auth_users
        WHERE (CAST(:userId AS NUMERIC(19, 0)) IS NULL OR id = :userId)
        ORDER BY id
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> userVersionRows(@Param("userId") Long userId);

    @Query(
        value = """
        SELECT user_id, scope_id, role_code, active, version, updated_at, updated_by
        FROM {h-schema}auth_user_roles
        WHERE scope_id > 0 AND user_id = :userId
        ORDER BY scope_id, role_code
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> scopedRoleRowsForUser(@Param("userId") long userId);

    @Query(
        value = """
        SELECT user_id, scope_id, role_code, active, version, updated_at, updated_by
        FROM {h-schema}auth_user_roles
        WHERE scope_id = :scopeId AND (CAST(:userId AS NUMERIC(19, 0)) IS NULL OR user_id = :userId)
        ORDER BY user_id, role_code
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> scopedRoleRowsForScope(@Param("scopeId") long scopeId, @Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET scope_membership_versions = CAST(:versions AS JSONB)
        WHERE id = :id
        """,
        nativeQuery = true
    )
    int updateMembershipVersionsJson(@Param("id") long id, @Param("versions") String versions);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}auth_users
        SET scope_membership_versions = CAST(:versions AS JSONB), version = version + 1,
            updated_at = CURRENT_TIMESTAMP, updated_by = :actor
        WHERE id = :user
        """,
        nativeQuery = true
    )
    int updateMembershipVersionsWithAudit(
        @Param("user") long user,
        @Param("versions") String versions,
        @Param("actor") long actor
    );

    /**
     * CAS và mốc thu hồi chạy trước ghi batch mapping trong transaction Service.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    default void prepareRoles(long id, Set<String> roles, long version, long actor) {
        BusinessRules.require(versionRoles(id, version, actor) == 1, ErrorCode.STALE_VERSION);
        Map<String, Object> userRow = userVersionRow(id);
        if (userRow == null || userRow.isEmpty()) return;
        Map<String, Long> versions = parseVersions(column(userRow, "scope_membership_versions"));
        Map<Long, List<Map<String, Object>>> byScope = new LinkedHashMap<>();
        for (Map<String, Object> row : scopedRoleRowsForUser(id)) {
            byScope.computeIfAbsent(longValue(column(row, "scope_id")), ignored -> new ArrayList<>()).add(row);
        }
        boolean changed = false;
        for (Map.Entry<Long, List<Map<String, Object>>> entry : byScope.entrySet()) {
            boolean removed = false;
            long maxVersion = 0;
            for (Map<String, Object> row : entry.getValue()) {
                maxVersion = Math.max(maxVersion, longValue(column(row, "version")));
                if (!roles.contains(stringValue(column(row, "role_code")))) removed = true;
            }
            if (removed) {
                String key = Long.toString(entry.getKey());
                long current = versions.getOrDefault(key, 0L);
                versions.put(key, Math.max(maxVersion, current) + 1);
                changed = true;
            }
        }
        if (changed) {
            updateMembershipVersionsJson(id, writeVersions(versions));
        }
    }

    @Query(
        value = """
        SELECT CASE WHEN EXISTS (
            SELECT 1
            FROM {h-schema}auth_user_roles ur
            JOIN {h-schema}auth_roles r ON r.code = ur.role_code
            WHERE ur.user_id = :id AND ur.scope_id = 0 AND r.protected_role
        ) THEN 1 ELSE 0 END
        """,
        nativeQuery = true
    )
    int protectedUserFlag(@Param("id") long id);

    default boolean protectedUser(long id) {
        return protectedUserFlag(id) > 0;
    }

    @Query(
        value = """
        SELECT r.protected_role, r.all_scopes, fr.target
        FROM {h-schema}auth_roles r
        LEFT JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
        LEFT JOIN {h-schema}auth_function_resources fr ON fr.function_code = rf.function_code
        WHERE r.code IN (:codes)
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> delegableRows(@Param("codes") Set<String> roles);

    /**
     * Role/function đang tắt vẫn được tính khi kiểm trần cấp quyền.
     */
    default void requireDelegableRoles(Set<String> roles) {
        if (roles.isEmpty()) return;
        for (Map<String, Object> row : delegableRows(roles)) {
            BusinessRules.require(!booleanValue(column(row, "protected_role")), ErrorCode.ACCESS_DENIED);
            String target = stringValue(column(row, "target"));
            if (target != null) {
                UserPrincipal.requireDelegable(Set.of(target));
                BusinessRules.require(
                    !booleanValue(column(row, "all_scopes")) ||
                        UserPrincipal.current().getGlobalTargets().contains(target),
                    ErrorCode.ACCESS_DENIED
                );
            }
        }
    }

    @Query(
        value = "SELECT CASE WHEN EXISTS ( SELECT 1 FROM {h-schema}auth_user_roles WHERE role_code = :code ) THEN 1 ELSE 0 END ",
        nativeQuery = true
    )
    int usesRoleFlag(@Param("code") String code);

    default boolean usesRole(String code) {
        return usesRoleFlag(code) > 0;
    }

    @Query(
        value = """
        SELECT COUNT(*)
        FROM {h-schema}carriers
        WHERE (CAST(:active AS BOOLEAN) IS NULL OR scope_active = :active)
            AND (LOWER(scope_code) LIKE :keyword ESCAPE '!' OR LOWER(scope_name_vi) LIKE :keyword ESCAPE '!'
                OR LOWER(scope_name_en) LIKE :keyword ESCAPE '!')
        """,
        nativeQuery = true
    )
    long scopeCount(@Param("active") Boolean active, @Param("keyword") String keyword);

    @Query(
        value = """
        SELECT scope_id AS id, scope_code AS code, scope_name_vi AS name_vi, scope_name_en AS name_en,
            scope_active AS active, scope_version AS version, updated_at, updated_by
        FROM {h-schema}carriers
        WHERE (CAST(:active AS BOOLEAN) IS NULL OR scope_active = :active)
            AND (LOWER(scope_code) LIKE :keyword ESCAPE '!' OR LOWER(scope_name_vi) LIKE :keyword ESCAPE '!'
                OR LOWER(scope_name_en) LIKE :keyword ESCAPE '!')
        ORDER BY scope_code
        OFFSET :offset ROWS FETCH NEXT :size ROWS ONLY
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> scopeRows(
        @Param("active") Boolean active,
        @Param("keyword") String keyword,
        @Param("size") int size,
        @Param("offset") long offset
    );

    @Transactional(readOnly = true)
    default PageResponse<RoleDTO> page(RoleSearch search) {
        String term =
            "%" +
            search
                .getQuery()
                .strip()
                .toLowerCase(Locale.ROOT)
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_") +
            "%";
        long total = scopeCount(search.getActive(), term);
        List<RoleDTO> rows = scopeRows(search.getActive(), term, search.getSize(), search.offset())
            .stream()
            .map(UserRoleRepo::scope)
            .toList();
        return PageResponse.of(rows, search, total);
    }

    @Query(
        value = """
        SELECT scope_id AS id, scope_code AS code, scope_name_vi AS name_vi, scope_name_en AS name_en,
            scope_active AS active, scope_version AS version, updated_at, updated_by
        FROM {h-schema}carriers
        WHERE scope_id = :id
        """,
        nativeQuery = true
    )
    Map<String, Object> scopeRow(@Param("id") long id);

    default RoleDTO find(long id) {
        Map<String, Object> row = scopeRow(id);
        return row == null || row.isEmpty() ? null : scope(row);
    }

    @Query(value = "SELECT COUNT(*) FROM {h-schema}carriers ", nativeQuery = true)
    long scopeCount();

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT NEXTVAL('carrier_scope_ids') ", nativeQuery = true)
    long nextScopeId();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE {h-schema}carriers
        SET scope_name_vi = :nameVi, scope_name_en = :nameEn, scope_active = :active, scope_version = scope_version + 1,
            updated_at = CURRENT_TIMESTAMP, updated_by = :actor
        WHERE scope_id = :id AND scope_version = :version
        """,
        nativeQuery = true
    )
    int saveRow(
        @Param("id") long id,
        @Param("version") Long version,
        @Param("nameVi") String nameVi,
        @Param("nameEn") String nameEn,
        @Param("active") boolean active,
        @Param("actor") long actor
    );

    @Transactional(propagation = Propagation.MANDATORY)
    default long save(long id, RoleRequest body, long actor) {
        BusinessRules.require(id > 0, ErrorCode.INVALID_REQUEST);
        int updated = saveRow(
            id,
            body.getVersion(),
            body.getNameVi().strip(),
            body.getNameEn().strip(),
            Boolean.TRUE.equals(body.getActive()),
            actor
        );
        BusinessRules.require(updated == 1, ErrorCode.STALE_VERSION);
        return id;
    }

    default RoleDTO member(long scope, long user) {
        Map<String, Object> userRow = userVersionRow(user);
        if (userRow == null || userRow.isEmpty()) return null;
        Map<String, Long> versions = parseVersions(column(userRow, "scope_membership_versions"));
        List<Map<String, Object>> roleRows = scopedRoleRowsForScope(scope, user);
        if (roleRows.isEmpty() && !versions.containsKey(Long.toString(scope))) return null;
        return buildMember(scope, userRow, versions.get(Long.toString(scope)), roleRows);
    }

    default List<RoleDTO> memberships(long user) {
        Map<String, Object> userRow = userVersionRow(user);
        if (userRow == null || userRow.isEmpty()) return List.of();
        Map<String, Long> versions = parseVersions(column(userRow, "scope_membership_versions"));
        Map<Long, List<Map<String, Object>>> byScope = new TreeMap<>();
        for (String key : versions.keySet()) {
            byScope.put(Long.parseLong(key), new ArrayList<>());
        }
        for (Map<String, Object> row : scopedRoleRowsForUser(user)) {
            byScope.computeIfAbsent(longValue(column(row, "scope_id")), ignored -> new ArrayList<>()).add(row);
        }
        BusinessRules.require(byScope.size() <= 32, ErrorCode.ACCESS_CAPACITY_REACHED, 32);
        List<RoleDTO> result = new ArrayList<>();
        for (Map.Entry<Long, List<Map<String, Object>>> entry : byScope.entrySet()) {
            result.add(
                buildMember(entry.getKey(), userRow, versions.get(Long.toString(entry.getKey())), entry.getValue())
            );
        }
        return result;
    }

    @Transactional(readOnly = true)
    default PageResponse<RoleDTO> members(long scope, UserSearch search) {
        Map<Long, List<Map<String, Object>>> rolesByUser = new LinkedHashMap<>();
        for (Map<String, Object> row : scopedRoleRowsForScope(scope, search.getUserId())) {
            rolesByUser.computeIfAbsent(longValue(column(row, "user_id")), ignored -> new ArrayList<>()).add(row);
        }
        String scopeKey = Long.toString(scope);
        List<RoleDTO> all = new ArrayList<>();
        for (Map<String, Object> userRow : userVersionRows(search.getUserId())) {
            long uid = longValue(column(userRow, "id"));
            Map<String, Long> versions = parseVersions(column(userRow, "scope_membership_versions"));
            List<Map<String, Object>> roleRows = rolesByUser.getOrDefault(uid, List.of());
            if (roleRows.isEmpty() && !versions.containsKey(scopeKey)) continue;
            all.add(buildMember(scope, userRow, versions.get(scopeKey), roleRows));
        }
        all.sort(Comparator.comparingLong(RoleDTO::getUserId));
        long total = all.size();
        int from = (int) Math.min(search.offset(), total);
        int to = (int) Math.min((long) from + search.getSize(), total);
        return PageResponse.of(all.subList(from, to), search, total);
    }

    default long membershipCount(long user) {
        Map<String, Object> userRow = userVersionRow(user);
        if (userRow == null || userRow.isEmpty()) return 0;
        Set<Long> scopes = new LinkedHashSet<>();
        for (String key : parseVersions(column(userRow, "scope_membership_versions")).keySet()) {
            scopes.add(Long.parseLong(key));
        }
        for (Map<String, Object> row : scopedRoleRowsForUser(user)) {
            scopes.add(longValue(column(row, "scope_id")));
        }
        return scopes.size();
    }

    /**
     * So version và giữ mốc trước batch thay mapping, kể cả tập role mới rỗng.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    default long prepareMembership(long scope, long user, long expectedVersion, long actor) {
        RoleDTO before = member(scope, user);
        long version = before == null ? 0 : before.getVersion();
        BusinessRules.require(expectedVersion == version, ErrorCode.STALE_VERSION);
        if (before == null) BusinessRules.require(membershipCount(user) < 32, ErrorCode.ACCESS_CAPACITY_REACHED, 32);
        Map<String, Object> userRow = userVersionRow(user);
        Map<String, Long> versions = parseVersions(column(userRow, "scope_membership_versions"));
        versions.put(Long.toString(scope), version + 1);
        updateMembershipVersionsWithAudit(user, writeVersions(versions), actor);
        return version;
    }

    @Query(
        value = """
        SELECT scope_id AS id, scope_code AS code, scope_name_vi AS name_vi, scope_name_en AS name_en,
            scope_active AS active, scope_version AS version, updated_at, updated_by
        FROM {h-schema}carriers c
        WHERE c.scope_active
            AND EXISTS (
            SELECT 1
            FROM {h-schema}auth_user_roles ur
            JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted
            JOIN {h-schema}auth_users u ON u.id = ur.user_id AND u.active AND NOT u.deleted
                AND NOT u.activation_pending
                AND NOT u.must_change_password
            WHERE ur.user_id = :user AND ur.scope_id = c.scope_id AND ur.active
        )
        ORDER BY c.scope_code
        FETCH FIRST 32 ROWS ONLY
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> mineRows(@Param("user") long user);

    @Transactional(readOnly = true)
    default List<RoleDTO> mine(long user) {
        return mineRows(user).stream().map(UserRoleRepo::scope).toList();
    }

    @Query(
        value = """
        SELECT CASE WHEN EXISTS (
            SELECT 1
            FROM {h-schema}auth_users u
            JOIN {h-schema}carriers c ON c.scope_id = :scope AND c.scope_active
            WHERE u.id = :user AND u.token_version = :tokenVersion AND u.active AND NOT u.deleted
                AND NOT u.activation_pending
                AND NOT u.must_change_password
        ) THEN 1 ELSE 0 END
        """,
        nativeQuery = true
    )
    int activeScopeSessionFlag(
        @Param("user") long user,
        @Param("tokenVersion") long version,
        @Param("scope") long scope
    );

    @Query(
        value = """
        SELECT DISTINCT fr.target
        FROM {h-schema}auth_user_roles ur
        JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted
        JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
        JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
        JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
        WHERE ur.user_id = :user AND ur.scope_id = 0 AND ur.active
            AND (r.all_scopes
                OR EXISTS (
                SELECT 1
                FROM {h-schema}auth_user_roles sr
                WHERE sr.user_id = :user AND sr.role_code = r.code AND sr.scope_id = :scope
                    AND sr.active
            ))
        ORDER BY fr.target
        """,
        nativeQuery = true
    )
    List<String> scopedTargetList(@Param("user") long user, @Param("scope") long scope);

    @Transactional(readOnly = true)
    default Set<String> targets(long user, long tokenVersion, long scope) {
        BusinessRules.require(activeScopeSessionFlag(user, tokenVersion, scope) > 0, ErrorCode.ACCESS_DENIED);
        return Set.copyOf(scopedTargetList(user, scope));
    }

    @Query(
        value = """
        SELECT CASE WHEN EXISTS (
            SELECT 1
            FROM {h-schema}carriers owner
            JOIN {h-schema}auth_users su ON su.id = :viewerId AND su.token_version = :viewerVersion
                AND su.active AND NOT su.deleted AND NOT su.activation_pending AND NOT su.must_change_password
            WHERE owner.scope_id = :scopeId AND owner.scope_active
                AND EXISTS (
                SELECT 1
                FROM {h-schema}auth_user_roles global_role
                JOIN {h-schema}auth_roles r ON r.code = global_role.role_code AND r.active AND NOT r.deleted
                JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
                JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
                JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
                WHERE global_role.user_id = su.id AND global_role.scope_id = 0
                    AND global_role.active
                    AND fr.target = :viewTarget
                    AND (r.all_scopes
                        OR EXISTS (
                        SELECT 1
                        FROM {h-schema}auth_user_roles scoped_role
                        WHERE scoped_role.user_id = su.id AND scoped_role.role_code = r.code
                            AND scoped_role.scope_id = owner.scope_id
                            AND scoped_role.active
                    ))
            )
        ) THEN 1 ELSE 0 END
        """,
        nativeQuery = true
    )
    int scopeAllowedFlag(
        @Param("scopeId") long scopeId,
        @Param("viewerId") long user,
        @Param("viewerVersion") long version,
        @Param("viewTarget") String target
    );

    default Boolean scopeAllowed(long scopeId, long user, long version, String target) {
        return scopeAllowedFlag(scopeId, user, version, target) > 0;
    }

    @Query(
        value = """
        SELECT CASE WHEN EXISTS (
            SELECT 1
            FROM {h-schema}auth_users u
            JOIN {h-schema}auth_user_roles ur ON ur.user_id = u.id AND ur.scope_id = 0 AND ur.active
            JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted AND r.all_scopes
            JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
            JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
            JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
            WHERE u.id = :viewerId AND u.token_version = :viewerVersion AND u.active AND NOT u.deleted
                AND NOT u.activation_pending
                AND NOT u.must_change_password
                AND fr.target = :viewTarget
        ) THEN 1 ELSE 0 END
        """,
        nativeQuery = true
    )
    int globalAllowedFlag(
        @Param("viewerId") long user,
        @Param("viewerVersion") long version,
        @Param("viewTarget") String target
    );

    default boolean globalAllowed(long user, long version, String target) {
        return globalAllowedFlag(user, version, target) > 0;
    }

    default void require(long scopeId) {
        UserPrincipal actor = UserPrincipal.current();
        BusinessRules.require(
            Boolean.TRUE.equals(scopeAllowed(scopeId, actor.id(), actor.tokenVersion(), actor.getTarget())),
            ErrorCode.ACCESS_DENIED
        );
    }

    default void requireGlobal(UserPrincipal actor) {
        UserPrincipal.requireCurrent(actor);
        BusinessRules.require(
            globalAllowed(actor.id(), actor.tokenVersion(), actor.getTarget()),
            ErrorCode.ACCESS_DENIED
        );
    }

    private static RoleDTO scope(Map<String, Object> row) {
        RoleDTO dto = new RoleDTO();
        dto.setId(longValue(column(row, "id")));
        dto.setScopeId(longValue(column(row, "id")));
        dto.setCode(stringValue(column(row, "code")));
        dto.setNameVi(stringValue(column(row, "name_vi")));
        dto.setNameEn(stringValue(column(row, "name_en")));
        dto.setActive(booleanValue(column(row, "active")));
        dto.setVersion(longValue(column(row, "version")));
        dto.setUpdatedAt(instantValue(column(row, "updated_at")));
        dto.setUpdatedBy(longValue(column(row, "updated_by")));
        return dto;
    }

    private static RoleDTO buildMember(
        long scope,
        Map<String, Object> userRow,
        Long rememberedVersion,
        List<Map<String, Object>> roleRows
    ) {
        RoleDTO dto = new RoleDTO();
        dto.setScopeId(scope);
        dto.setUserId(longValue(column(userRow, "id")));
        dto.setUsername(stringValue(column(userRow, "username")));
        Set<String> codes = new LinkedHashSet<>();
        boolean active = !roleRows.isEmpty();
        long maxRoleVersion = 0;
        Instant updatedAt = instantValue(column(userRow, "updated_at"));
        long updatedBy = longValue(column(userRow, "updated_by"));
        Instant maxRoleUpdatedAt = null;
        for (Map<String, Object> roleRow : roleRows) {
            codes.add(stringValue(column(roleRow, "role_code")));
            if (!booleanValue(column(roleRow, "active"))) active = false;
            maxRoleVersion = Math.max(maxRoleVersion, longValue(column(roleRow, "version")));
            Instant rowUpdated = instantValue(column(roleRow, "updated_at"));
            if (rowUpdated != null && (maxRoleUpdatedAt == null || rowUpdated.isAfter(maxRoleUpdatedAt))) {
                maxRoleUpdatedAt = rowUpdated;
                updatedBy = longValue(column(roleRow, "updated_by"));
            }
        }
        dto.setRoles(Set.copyOf(codes));
        dto.setActive(active);
        dto.setVersion(rememberedVersion != null ? rememberedVersion : maxRoleVersion);
        dto.setUpdatedAt(maxRoleUpdatedAt != null ? maxRoleUpdatedAt : updatedAt);
        dto.setUpdatedBy(updatedBy);
        return dto;
    }

    private static Map<String, Long> parseVersions(Object raw) {
        String text = stringValue(raw);
        if (text == null || text.isBlank()) return new LinkedHashMap<>();
        try {
            Map<String, Long> parsed = JSON.readValue(text, VERSION_MAP);
            return parsed == null ? new LinkedHashMap<>() : new LinkedHashMap<>(parsed);
        } catch (IOException error) {
            throw new BusinessException(ErrorCode.DATABASE_UNAVAILABLE);
        }
    }

    private static String writeVersions(Map<String, Long> versions) {
        try {
            return JSON.writeValueAsString(versions);
        } catch (IOException error) {
            throw new BusinessException(ErrorCode.DATABASE_UNAVAILABLE);
        }
    }

    static String visibleSql() {
        return VISIBLE;
    }

    /**
     * Chỉ đổi tên bind của endpoint đích, giữ nguyên toàn bộ predicate scope/role/function.
     */
    static String visibleSql(String targetParameter) {
        if (!Set.of("viewTarget", "updateTarget", "assignTarget").contains(targetParameter)) {
            throw new IllegalArgumentException("Tên tham số scope không hợp lệ");
        }
        return VISIBLE.replace(":viewTarget", ":" + targetParameter);
    }

    static void bindVisible(BiConsumer<String, Object> bind) {
        bindVisible(bind, UserPrincipal.current().getTarget(), "viewTarget");
    }

    /**
     * Khả năng UPDATE kiểm endpoint đích riêng, không dùng quyền GET của trang đang xem.
     */
    static void bindVisible(BiConsumer<String, Object> bind, String target) {
        bindVisible(bind, target, "updateTarget");
    }

    static void bindVisible(BiConsumer<String, Object> bind, String target, String targetParameter) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (
            auth == null ||
            !(auth.getPrincipal() instanceof UserPrincipal actor) ||
            actor.id() == null ||
            actor.id() <= 0 ||
            target == null
        ) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        visibleSql(targetParameter);
        bind.accept("viewerId", actor.id());
        bind.accept("viewerVersion", actor.tokenVersion());
        bind.accept(targetParameter, target);
    }

    static void requireSameScope(long parentScope, long childScope) {
        if (parentScope < 1 || parentScope != childScope) throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
}
