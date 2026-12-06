package vn.vietroute.business.catalog.repo.custom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vn.vietroute.common.base.BaseRepository;

/**
 * SQL ghi batch theo tập; caller sở hữu transaction/connection và quyền nghiệp vụ.
 */
@Repository
@RequiredArgsConstructor
public class CategoryCustomRepo {

    private final ObjectMapper json;

    /**
     * Seed giá trị nền bằng batch; không phục hồi mục đã tắt hoặc ghi đè props đã sửa.
     */
    public void seedCatalogs(Connection connection) throws SQLException {
        if (BaseRepository.isOracle(connection)) {
            seedCatalogsOracle(connection);
            return;
        }
        try (
            PreparedStatement insert = connection.prepareStatement(
                """
                INSERT INTO category(type, ref_type, code, name, props, sort_order)
                SELECT 'VALUE', seed.ref_type, seed.code, seed.name, JSONB_BUILD_OBJECT('nameEn', seed.name_en) ||
                    CASE WHEN seed.seats IS NULL THEN '{}' ::JSONB ELSE JSONB_BUILD_OBJECT('seatCount', seed.seats) END,
                    seed.sort_order
                FROM (VALUES
                    ('VEHICLE_TYPE', 'SEAT', 'Ghế ngồi', 'Seated coach', 45, 0),
                    ('VEHICLE_TYPE', 'SLEEPER', 'Giường nằm', 'Sleeper coach', 40, 1),
                    ('VEHICLE_TYPE', 'LIMOUSINE', 'Limousine', 'Limousine', 9, 2),
                    ('BOOKING_SOURCE', 'WEB', 'Đặt trên website', 'Website', NULL, 3),
                    ('BOOKING_SOURCE', 'PHONE', 'Đặt qua điện thoại', 'Phone', NULL, 4)
                ) seed(ref_type, code, name, name_en, seats, sort_order)
                JOIN category g ON g.group_code = seed.ref_type AND g.active
                WHERE NOT EXISTS (
                    SELECT 1 FROM category c WHERE c.ref_type = seed.ref_type AND c.code = seed.code
                )
                    ON CONFLICT(ref_type, code) DO NOTHING
                """
            )
        ) {
            insert.executeUpdate();
        }
        seedAdministrative(connection);
    }

    /**
     * Bộ nguồn đã đối chiếu nằm trong artifact; hai INSERT theo tập, không gọi HTTP lúc startup.
     */
    private void seedAdministrative(Connection connection) throws SQLException {
        String source = loadAdministrativeDataset();
        // Giữ mã nghiệp vụ/ID cũ của 12 tỉnh đã có trong bộ tuyến; mã NSO lưu riêng dạng chuỗi.
        String provinces = """
        INSERT INTO category(type, ref_type, code, name, props, sort_order)
        SELECT 'VALUE', 'PROVINCE', p. "localCode", p.name,
            JSONB_BUILD_OBJECT('nameEn', p. "nameEn", 'administrativeCode', p.code, 'divisionType', p.
                "divisionType"), p.code::INTEGER
        FROM JSONB_TO_RECORDSET((?::JSONB)-> 'provinces') p(
            code TEXT, name TEXT, "nameEn" TEXT, "divisionType" TEXT, "localCode" TEXT
        )
        JOIN category g ON g.group_code = 'PROVINCE' AND g.active
        WHERE NOT EXISTS (
            SELECT 1 FROM category c WHERE c.ref_type = 'PROVINCE' AND c.code = p. "localCode"
        )
            ON CONFLICT(ref_type, code) DO NOTHING
        """;
        try (PreparedStatement insert = connection.prepareStatement(provinces)) {
            insert.setString(1, source);
            insert.executeUpdate();
        }
        String wards = """
        INSERT INTO category(type, ref_type, code, parent_id, name, props, sort_order)
        SELECT 'VALUE', 'WARD', w.code, c.id, w.name,
            JSONB_BUILD_OBJECT('nameEn', w.name, 'administrativeCode', w.code, 'divisionType', w. "divisionType"), 0
        FROM JSONB_TO_RECORDSET((?::JSONB)-> 'provinces') p("localCode" TEXT, wards JSONB)
        JOIN category c ON c.type = 'VALUE' AND c.ref_type = 'PROVINCE' AND c.code = p. "localCode" AND c.active
        JOIN category g ON g.group_code = 'WARD' AND g.active
        CROSS JOIN LATERAL JSONB_TO_RECORDSET(p.wards) w(code TEXT, name TEXT, "divisionType" TEXT)
        WHERE NOT EXISTS (
            SELECT 1 FROM category item WHERE item.ref_type = 'WARD' AND item.code = w.code
        )
            ON CONFLICT(ref_type, code) DO NOTHING
        """;
        try (PreparedStatement insert = connection.prepareStatement(wards)) {
            insert.setString(1, source);
            insert.executeUpdate();
        }
    }

    private void seedCatalogsOracle(Connection connection) throws SQLException {
        Object[][] defaults = {
            { "VEHICLE_TYPE", "SEAT", "Ghế ngồi", "{\"nameEn\":\"Seated coach\",\"seatCount\":45}", 0 },
            { "VEHICLE_TYPE", "SLEEPER", "Giường nằm", "{\"nameEn\":\"Sleeper coach\",\"seatCount\":40}", 1 },
            { "VEHICLE_TYPE", "LIMOUSINE", "Limousine", "{\"nameEn\":\"Limousine\",\"seatCount\":9}", 2 },
            { "BOOKING_SOURCE", "WEB", "Đặt trên website", "{\"nameEn\":\"Website\"}", 3 },
            { "BOOKING_SOURCE", "PHONE", "Đặt qua điện thoại", "{\"nameEn\":\"Phone\"}", 4 },
        };
        try (
            PreparedStatement insert = connection.prepareStatement(
                """
                INSERT INTO category(type, ref_type, code, name, props, sort_order)
                SELECT 'VALUE', ?, ?, ?, ?, ?
                FROM category g
                WHERE g.group_code = ? AND g.active
                    AND NOT EXISTS (SELECT 1 FROM category c WHERE c.ref_type = ? AND c.code = ?)
                """
            )
        ) {
            for (Object[] item : defaults) {
                String refType = (String) item[0];
                String code = (String) item[1];
                insert.setString(1, refType);
                insert.setString(2, code);
                insert.setString(3, (String) item[2]);
                insert.setString(4, (String) item[3]);
                insert.setInt(5, (Integer) item[4]);
                insert.setString(6, refType);
                insert.setString(7, refType);
                insert.setString(8, code);
                insert.addBatch();
            }
            insert.executeBatch();
        }
        JsonNode root;
        try {
            root = json.readTree(loadAdministrativeDataset());
        } catch (IOException exception) {
            throw new SQLException("Cannot parse administrative dataset", exception);
        }
        try (
            PreparedStatement insertProvince = connection.prepareStatement(
                """
                INSERT INTO category(type, ref_type, code, name, props, sort_order)
                SELECT 'VALUE', 'PROVINCE', ?, ?, ?, ?
                FROM category g
                WHERE g.group_code = 'PROVINCE' AND g.active
                    AND NOT EXISTS (SELECT 1 FROM category c WHERE c.ref_type = 'PROVINCE' AND c.code = ?)
                """
            )
        ) {
            for (JsonNode province : root.path("provinces")) {
                String localCode = province.path("localCode").asText();
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("nameEn", province.path("nameEn").asText());
                props.put("administrativeCode", province.path("code").asText());
                props.put("divisionType", province.path("divisionType").asText());
                insertProvince.setString(1, localCode);
                insertProvince.setString(2, province.path("name").asText());
                insertProvince.setString(3, writeJson(props));
                insertProvince.setInt(4, Integer.parseInt(province.path("code").asText()));
                insertProvince.setString(5, localCode);
                insertProvince.addBatch();
            }
            insertProvince.executeBatch();
        }
        try (
            PreparedStatement insertWard = connection.prepareStatement(
                """
                INSERT INTO category(type, ref_type, code, parent_id, name, props, sort_order)
                SELECT 'VALUE', 'WARD', ?, p.id, ?, ?, 0
                FROM category p
                JOIN category g ON g.group_code = 'WARD' AND g.active
                WHERE p.type = 'VALUE' AND p.ref_type = 'PROVINCE' AND p.code = ? AND p.active
                    AND NOT EXISTS (SELECT 1 FROM category item WHERE item.ref_type = 'WARD' AND item.code = ?)
                """
            )
        ) {
            int batch = 0;
            for (JsonNode province : root.path("provinces")) {
                String localCode = province.path("localCode").asText();
                for (JsonNode ward : province.path("wards")) {
                    String wardCode = ward.path("code").asText();
                    String wardName = ward.path("name").asText();
                    Map<String, Object> props = new LinkedHashMap<>();
                    props.put("nameEn", wardName);
                    props.put("administrativeCode", wardCode);
                    props.put("divisionType", ward.path("divisionType").asText());
                    insertWard.setString(1, wardCode);
                    insertWard.setString(2, wardName);
                    insertWard.setString(3, writeJson(props));
                    insertWard.setString(4, localCode);
                    insertWard.setString(5, wardCode);
                    insertWard.addBatch();
                    if (++batch % 500 == 0) {
                        insertWard.executeBatch();
                    }
                }
            }
            if (batch % 500 != 0) {
                insertWard.executeBatch();
            }
        }
    }

    private String loadAdministrativeDataset() throws SQLException {
        try (
            InputStream input = CategoryCustomRepo.class.getResourceAsStream("/bootstrap/administrative-divisions.json")
        ) {
            if (input == null) throw new IOException("Administrative dataset missing");
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new SQLException("Cannot load administrative dataset", exception);
        }
    }

    private String writeJson(Map<String, Object> value) throws SQLException {
        try {
            return json.writeValueAsString(value);
        } catch (IOException exception) {
            throw new SQLException("Cannot serialize category props", exception);
        }
    }
}
