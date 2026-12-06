package vn.vietroute.business.bootstrap.repo.custom;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import vn.vietroute.business.bootstrap.dto.response.BusinessDataResponse;

/**
 * Khởi tạo dữ liệu nền (danh mục, nhà xe, xe, tài xế, tuyến mẫu) cho Oracle 26ai bằng SQL native theo tập (JSON_TABLE),
 * không dùng vòng lặp query/save từng dòng.
 */
final class BusinessDataOracleFoundationSeed {

    BusinessDataResponse seedRows(Connection connection, long actor, JsonNode data) throws SQLException {
        int created = 0;
        created += insertSet(
            connection,
            """
            INSERT INTO category(type, ref_type, code, name, props, sort_order, created_by, updated_by)
            SELECT 'VALUE', x.type, x.code, x.name_vi,
                CASE WHEN x.type = 'VEHICLE_TYPE'
                    THEN JSON_OBJECT('nameEn' VALUE x.name_en,
                        'seatCount' VALUE CASE x.code WHEN 'SEAT' THEN 45 WHEN 'SLEEPER' THEN 40 ELSE 9 END
                        RETURNING JSON)
                    ELSE JSON_OBJECT('nameEn' VALUE x.name_en RETURNING JSON)
                END,
                x.sort_order, ?, ?
            FROM JSON_TABLE(?, '$[*]' COLUMNS (
                type VARCHAR2(64 CHAR) PATH '$.type',
                code VARCHAR2(64 CHAR) PATH '$.code',
                name_vi VARCHAR2(120 CHAR) PATH '$.nameVi',
                name_en VARCHAR2(120 CHAR) PATH '$.nameEn',
                sort_order NUMBER(10) PATH '$.sortOrder'
            )) x
            WHERE NOT EXISTS (SELECT 1 FROM category c WHERE c.ref_type = x.type AND c.code = x.code)
            """,
            actor,
            data.path("catalogs").toString()
        );
        created += insertSet(
            connection,
            """
            INSERT INTO category(type, ref_type, code, name, props, sort_order, active, created_by, updated_by)
            SELECT 'VALUE', 'PROVINCE', x.code, x.name_vi,
                JSON_OBJECT('nameEn' VALUE x.name_en RETURNING JSON),
                x.sort_order, CASE WHEN x.active = 'false' THEN FALSE ELSE TRUE END, ?, ?
            FROM JSON_TABLE(?, '$[*]' COLUMNS (
                code VARCHAR2(64 CHAR) PATH '$.code',
                name_vi VARCHAR2(120 CHAR) PATH '$.nameVi',
                name_en VARCHAR2(120 CHAR) PATH '$.nameEn',
                sort_order NUMBER(10) PATH '$.sortOrder',
                active VARCHAR2(8 CHAR) PATH '$.active'
            )) x
            WHERE NOT EXISTS (SELECT 1 FROM category c WHERE c.ref_type = 'PROVINCE' AND c.code = x.code)
            """,
            actor,
            data.path("provinces").toString()
        );
        created += insertSet(
            connection,
            """
            INSERT INTO category(type, ref_type, code, parent_id, name, props, sort_order, active, created_by, updated_by)
            SELECT 'VALUE', 'LOCATION', x.code, w.id, x.name_vi,
                JSON_OBJECT('nameEn' VALUE x.name_en, 'address' VALUE x.address,
                    'latitude' VALUE x.latitude, 'longitude' VALUE x.longitude RETURNING JSON),
                x.sort_order, CASE WHEN x.active = 'false' THEN FALSE ELSE TRUE END, ?, ?
            FROM JSON_TABLE(?, '$[*]' COLUMNS (
                code VARCHAR2(64 CHAR) PATH '$.code',
                province_code VARCHAR2(64 CHAR) PATH '$.provinceCode',
                ward_code VARCHAR2(64 CHAR) PATH '$.wardCode',
                name_vi VARCHAR2(120 CHAR) PATH '$.nameVi',
                name_en VARCHAR2(120 CHAR) PATH '$.nameEn',
                address VARCHAR2(500 CHAR) PATH '$.address',
                latitude NUMBER(12, 6) PATH '$.latitude',
                longitude NUMBER(12, 6) PATH '$.longitude',
                sort_order NUMBER(10) PATH '$.sortOrder',
                active VARCHAR2(8 CHAR) PATH '$.active'
            )) x
            JOIN category p ON p.type = 'VALUE' AND p.ref_type = 'PROVINCE' AND p.code = x.province_code
            JOIN category w ON w.type = 'VALUE' AND w.ref_type = 'WARD' AND w.code = x.ward_code AND w.parent_id = p.id
            WHERE NOT EXISTS (SELECT 1 FROM category c WHERE c.ref_type = 'LOCATION' AND c.code = x.code)
            """,
            actor,
            data.path("locations").toString()
        );
        int carriersAdded = insertSet(
            connection,
            """
            INSERT INTO carriers(scope_id, scope_code, scope_name_vi, scope_name_en, code, name, phone,
                description, active, created_by, updated_by)
            SELECT carrier_scope_ids.NEXTVAL, 'CARRIER_' || x.code, x.name, x.name, x.code, x.name, x.phone,
                x.description, CASE WHEN x.active = 'false' THEN FALSE ELSE TRUE END, ?, ?
            FROM JSON_TABLE(?, '$[*]' COLUMNS (
                code VARCHAR2(64 CHAR) PATH '$.code',
                name VARCHAR2(120 CHAR) PATH '$.name',
                phone VARCHAR2(32 CHAR) PATH '$.phone',
                description VARCHAR2(1000 CHAR) PATH '$.description',
                active VARCHAR2(8 CHAR) PATH '$.active'
            )) x
            WHERE NOT EXISTS (SELECT 1 FROM carriers c WHERE c.code = x.code)
            """,
            actor,
            data.path("carriers").toString()
        );
        created += carriersAdded;
        if (carriersAdded > 0) {
            try (
                PreparedStatement history = connection.prepareStatement(
                    """
                    INSERT INTO auth_access_changes(event_type, target_kind, target_key, actor_id, before_state,
                        after_state, created_by, updated_by)
                    SELECT 'SCOPE_CREATED', 'SCOPE', c.scope_code, ?, JSON('{}'),
                        JSON_OBJECT(
                            'roles' VALUE JSON_ARRAY(),
                            'permissions' VALUE JSON_ARRAY(),
                            'resources' VALUE JSON_ARRAY(),
                            'mappingCount' VALUE 0,
                            'code' VALUE c.scope_code,
                            'active' VALUE c.scope_active
                            RETURNING JSON
                        ), ?, ?
                    FROM carriers c
                    WHERE NOT EXISTS (
                        SELECT 1 FROM auth_access_changes h
                        WHERE h.event_type = 'SCOPE_CREATED' AND h.target_kind = 'SCOPE' AND h.target_key = c.scope_code
                    )
                    """
                )
            ) {
                history.setLong(1, actor);
                history.setLong(2, actor);
                history.setLong(3, actor);
                history.executeUpdate();
            }
        }
        created += insertSet(
            connection,
            """
            INSERT INTO carrier_vehicles(carrier_id, scope_id, code, plate_number, vehicle_type_id,
                capacity, active, created_by, updated_by)
            SELECT c.id, c.scope_id, x.code, x.plate_number, t.id, x.capacity,
                CASE WHEN x.active = 'false' THEN FALSE ELSE TRUE END, ?, ?
            FROM JSON_TABLE(?, '$[*]' COLUMNS (
                carrier_code VARCHAR2(64 CHAR) PATH '$.carrierCode',
                code VARCHAR2(64 CHAR) PATH '$.code',
                plate_number VARCHAR2(20 CHAR) PATH '$.plateNumber',
                type_code VARCHAR2(64 CHAR) PATH '$.typeCode',
                capacity NUMBER(10) PATH '$.capacity',
                active VARCHAR2(8 CHAR) PATH '$.active'
            )) x
            JOIN carriers c ON c.code = x.carrier_code
            JOIN category t ON t.type = 'VALUE' AND t.ref_type = 'VEHICLE_TYPE' AND t.code = x.type_code
            WHERE NOT EXISTS (SELECT 1 FROM carrier_vehicles v WHERE v.carrier_id = c.id AND v.code = x.code)
            """,
            actor,
            data.path("vehicles").toString()
        );
        created += insertSet(
            connection,
            """
            INSERT INTO carrier_drivers(carrier_id, scope_id, code, name, phone,
                active, created_by, updated_by)
            SELECT c.id, c.scope_id, x.code, x.name, x.phone,
                CASE WHEN x.active = 'false' THEN FALSE ELSE TRUE END, ?, ?
            FROM JSON_TABLE(?, '$[*]' COLUMNS (
                carrier_code VARCHAR2(64 CHAR) PATH '$.carrierCode',
                code VARCHAR2(64 CHAR) PATH '$.code',
                name VARCHAR2(120 CHAR) PATH '$.name',
                phone VARCHAR2(30 CHAR) PATH '$.phone',
                active VARCHAR2(8 CHAR) PATH '$.active'
            )) x
            JOIN carriers c ON c.code = x.carrier_code
            WHERE NOT EXISTS (SELECT 1 FROM carrier_drivers d WHERE d.carrier_id = c.id AND d.code = x.code)
            """,
            actor,
            data.path("drivers").toString()
        );
        int catalogs = data.path("catalogs").size(),
            provinces = data.path("provinces").size(),
            locations = data.path("locations").size(),
            companies = data.path("carriers").size(),
            vehicles = data.path("vehicles").size(),
            drivers = data.path("drivers").size();
        return new BusinessDataResponse(
            created,
            catalogs + provinces + locations + companies + vehicles + drivers - created,
            catalogs,
            provinces,
            locations,
            companies,
            vehicles,
            drivers
        );
    }

    void seedRoutes(Connection connection) throws SQLException {
        try (
            PreparedStatement routes = connection.prepareStatement(
                """
                INSERT INTO carrier_routes(carrier_id, scope_id, code, name_vi, name_en, description)
                SELECT c.id, c.scope_id, x.code, x.name_vi, x.name_en,
                    'Tuyến nền VietRoute; thời gian và giá chặng do dự án tạo để nghiệm thu, cần xác nhận trước khi công bố chuyến.'
                FROM (
                    SELECT 'VRMIENNAM' AS carrier_code, 'HCMHANOI' AS code,
                        'Thành phố Hồ Chí Minh — Đà Nẵng — Hà Nội' AS name_vi,
                        'Ho Chi Minh City — Da Nang — Hanoi' AS name_en FROM DUAL
                    UNION ALL
                    SELECT 'VRBACNAM', 'HANOIHCM', 'Hà Nội — Đà Nẵng — Thành phố Hồ Chí Minh',
                        'Hanoi — Da Nang — Ho Chi Minh City' FROM DUAL
                ) x
                JOIN carriers c ON c.code = x.carrier_code
                WHERE NOT EXISTS (SELECT 1 FROM carrier_routes r WHERE r.carrier_id = c.id AND r.code = x.code)
                """
            );
            PreparedStatement stops = connection.prepareStatement(
                """
                INSERT INTO carrier_route_stops(route_id, carrier_id, scope_id, location_id, stop_order,
                    arrival_offset_minutes, departure_offset_minutes, cumulative_fare, pickup_allowed, dropoff_allowed)
                SELECT r.id, r.carrier_id, r.scope_id, l.id, x.position, x.arrival, x.departure, x.fare,
                    x.pickup, x.dropoff
                FROM (
                    SELECT 'HCMHANOI' AS route_code, 'VRTHUDUC' AS location_code, 1 AS position, 0 AS arrival,
                        0 AS departure, 0 AS fare, TRUE AS pickup, FALSE AS dropoff FROM DUAL
                    UNION ALL SELECT 'HCMHANOI', 'VRDANANG', 2, 1080, 1110, 450000, TRUE, TRUE FROM DUAL
                    UNION ALL SELECT 'HCMHANOI', 'VRHANOI', 3, 2040, 2040, 900000, FALSE, TRUE FROM DUAL
                    UNION ALL SELECT 'HANOIHCM', 'VRHANOI', 1, 0, 0, 0, TRUE, FALSE FROM DUAL
                    UNION ALL SELECT 'HANOIHCM', 'VRDANANG', 2, 960, 990, 450000, TRUE, TRUE FROM DUAL
                    UNION ALL SELECT 'HANOIHCM', 'VRTHUDUC', 3, 2040, 2040, 900000, FALSE, TRUE FROM DUAL
                ) x
                JOIN carrier_routes r ON r.code = x.route_code
                JOIN carriers c ON c.id = r.carrier_id AND c.code IN ('VRMIENNAM', 'VRBACNAM')
                JOIN category l ON l.type = 'VALUE' AND l.ref_type = 'LOCATION' AND l.code = x.location_code
                WHERE r.created_by = 0
                    AND NOT EXISTS (
                        SELECT 1 FROM carrier_route_stops s WHERE s.route_id = r.id AND s.stop_order = x.position
                    )
                """
            )
        ) {
            routes.executeUpdate();
            stops.executeUpdate();
        }
    }

    private static int insertSet(Connection connection, String sql, long actor, String payload) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(sql)) {
            query.setLong(1, actor);
            query.setLong(2, actor);
            query.setString(3, payload);
            return query.executeUpdate();
        }
    }
}
