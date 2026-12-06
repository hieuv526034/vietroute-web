package vn.vietroute.business.bootstrap.repo;

import static vn.vietroute.common.base.BaseRepository.column;
import static vn.vietroute.common.base.BaseRepository.stringValue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.vietroute.business.carrier.entity.Carrier;
import vn.vietroute.common.constant.ErrorCode;
import vn.vietroute.common.exception.BusinessException;

/** SQL native và ánh xạ của BusinessDataRepo; transaction ghi thuộc Service. */
public interface BusinessDataRepo extends Repository<Carrier, Long> {
    ObjectMapper JSON = new ObjectMapper();

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(
        value = """
        SELECT CAST(PG_ADVISORY_XACT_LOCK(781205611) AS TEXT) AS auth_lock, CAST(PG_ADVISORY_XACT_LOCK(781205690) AS
            TEXT) AS seed_lock
        """,
        nativeQuery = true
    )
    Map<String, Object> lockSeed();

    @Query(value = "SELECT code, name FROM {h-schema}carriers ", nativeQuery = true)
    List<Map<String, Object>> carrierNames();

    default Map<String, Object> validateFoundation(String carriers) {
        Map<String, String> existing = new LinkedHashMap<>();
        for (Map<String, Object> row : carrierNames()) {
            existing.put(stringValue(column(row, "code")), stringValue(column(row, "name")));
        }
        long missing = 0;
        boolean collision = false;
        try {
            for (JsonNode item : JSON.readTree(carriers)) {
                String code = item.path("code").asText();
                String name = item.path("name").asText();
                if (!existing.containsKey(code)) {
                    missing++;
                } else if (!name.equals(existing.get(code))) {
                    collision = true;
                }
            }
        } catch (IOException error) {
            throw new BusinessException(ErrorCode.DATABASE_UNAVAILABLE);
        }
        return Map.of("scope_count", existing.size() + missing, "collision", collision);
    }
}
