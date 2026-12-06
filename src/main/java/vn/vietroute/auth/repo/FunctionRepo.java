package vn.vietroute.auth.repo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.vietroute.auth.dto.FunctionDTO;
import vn.vietroute.auth.dto.search.FunctionSearch;
import vn.vietroute.auth.entity.Function;
import vn.vietroute.common.base.BaseRepository;

/**
 * SQL dùng schema Hibernate. Transaction đọc đặt ở default method được service gọi qua proxy;
 * các query bên trong tham gia giao dịch đó, không trông chờ annotation ở lời gọi nội bộ.
 */
public interface FunctionRepo extends JpaRepository<Function, String> {
    /**
     * LIKE escape giữ nguyên %, _ và !; count và trang dùng cùng điều kiện.
     */
    @Transactional(readOnly = true)
    default Page<Function> search(FunctionSearch search) {
        String keyword =
            "%" +
            search.getQuery().toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") +
            "%";
        return searchByFilters(keyword, search.getActive(), PageRequest.of(search.getPage(), search.getSize()));
    }

    @Query(
        value = """
        SELECT f.*
        FROM {h-schema}auth_functions f
        WHERE NOT f.deleted
            AND (CAST(:active AS BOOLEAN) IS NULL OR f.active = :active)
            AND (LOWER(f.code) LIKE :keyword ESCAPE '!'
                OR LOWER(f.name_vi) LIKE :keyword ESCAPE '!'
                OR LOWER(f.name_en) LIKE :keyword ESCAPE '!')
        ORDER BY f.code
        """,
        countQuery = """
        SELECT COUNT(*)
        FROM {h-schema}auth_functions f
        WHERE NOT f.deleted
            AND (CAST(:active AS BOOLEAN) IS NULL OR f.active = :active)
            AND (LOWER(f.code) LIKE :keyword ESCAPE '!'
                OR LOWER(f.name_vi) LIKE :keyword ESCAPE '!'
                OR LOWER(f.name_en) LIKE :keyword ESCAPE '!')
        """,
        nativeQuery = true
    )
    Page<Function> searchByFilters(@Param("keyword") String keyword, @Param("active") Boolean active, Pageable page);

    /**
     * Khóa một function trên transaction của service; giữ bản ghi kể cả khi đã ngừng.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT f.* FROM {h-schema}auth_functions f WHERE f.code = :code FOR UPDATE ", nativeQuery = true)
    Function lock(@Param("code") String code);

    /**
     * Đọc grant hiện hành theo user; không suy quyền từ role trong token hoặc cache.
     */
    @Query(
        value = """
        SELECT DISTINCT f.code, f.name_vi, f.name_en, fr.kind, fr.target
        FROM {h-schema}auth_users u
        JOIN {h-schema}auth_user_roles ur ON ur.user_id = u.id AND ur.scope_id = 0 AND ur.active
        JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted
        JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
        JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
        JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
        WHERE u.id = :userId AND u.active AND NOT u.deleted AND NOT u.activation_pending
            AND NOT u.must_change_password
        ORDER BY f.code, fr.target
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> capabilityRows(@Param("userId") long userId);

    @Transactional(readOnly = true)
    default List<FunctionDTO> capabilities(long user) {
        Map<String, FunctionDTO> found = new LinkedHashMap<>();
        Map<String, Set<String>> targets = new LinkedHashMap<>();
        for (Map<String, Object> row : capabilityRows(user)) {
            String code = BaseRepository.stringValue(BaseRepository.column(row, "code"));
            FunctionDTO dto = found.get(code);
            if (dto == null) {
                dto = new FunctionDTO();
                dto.setCode(code);
                dto.setFunction(code);
                dto.setNameVi(BaseRepository.stringValue(BaseRepository.column(row, "name_vi")));
                dto.setNameEn(BaseRepository.stringValue(BaseRepository.column(row, "name_en")));
                found.put(code, dto);
                targets.put(code, new LinkedHashSet<>());
            }
            if ("MENU".equals(BaseRepository.stringValue(BaseRepository.column(row, "kind")))) dto.setView(true);
            targets.get(code).add(BaseRepository.stringValue(BaseRepository.column(row, "target")));
        }
        found.forEach((code, dto) -> dto.setTargets(Set.copyOf(targets.get(code))));
        return List.copyOf(found.values());
    }

    @Query(
        value = """
        SELECT target, name_vi, name_en, icon
        FROM (
            SELECT fr.target, fr.name_vi, fr.name_en, fr.icon,
                ROW_NUMBER() OVER (PARTITION BY fr.target ORDER BY f.sort_order, fr.sort_order, f.code) AS rn
            FROM {h-schema}auth_users u
            JOIN {h-schema}auth_user_roles ur ON ur.user_id = u.id AND ur.scope_id = 0 AND ur.active
            JOIN {h-schema}auth_roles r ON r.code = ur.role_code AND r.active AND NOT r.deleted
            JOIN {h-schema}auth_role_functions rf ON rf.role_code = r.code
            JOIN {h-schema}auth_functions f ON f.code = rf.function_code AND f.active AND NOT f.deleted
            JOIN {h-schema}auth_function_resources fr ON fr.function_code = f.code
            WHERE u.id = :userId AND u.active AND NOT u.deleted AND NOT u.activation_pending
                AND NOT u.must_change_password
                AND fr.kind = 'MENU' AND fr.http_method = 'GET'
        ) ranked
        WHERE rn = 1
        ORDER BY target
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> navigationRows(@Param("userId") long userId);

    @Transactional(readOnly = true)
    default List<FunctionDTO> navigation(long user, String current, Locale locale) {
        List<FunctionDTO> result = new ArrayList<>();
        for (Map<String, Object> row : navigationRows(user)) {
            String path = BaseRepository.stringValue(BaseRepository.column(row, "target")).substring(4);
            if (path.contains("{")) continue;
            FunctionDTO dto = new FunctionDTO();
            dto.setPath(path);
            dto.setName(
                BaseRepository.nonNullStringValue(
                    BaseRepository.column(row, "en".equals(locale.getLanguage()) ? "name_en" : "name_vi")
                )
            );
            dto.setIcon(BaseRepository.stringValue(BaseRepository.column(row, "icon")));
            dto.setActive(current.equals(path));
            result.add(dto);
        }
        return List.copyOf(result);
    }
}
