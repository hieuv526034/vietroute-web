package vn.vietroute.business.bootstrap.repo.custom;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * Khởi tạo snapshot vận hành (tuyến, chuyến, điểm dừng, chặng, đơn đặt) cho Oracle 26ai hoàn toàn bằng SQL native
 * theo tập (JSON_TABLE, CTE, MERGE), không dùng vòng lặp query/save từng dòng.
 */
final class BusinessDataOracleOperationsSeed {

    void seedOperations(Connection connection, JsonNode data) throws SQLException {
        String payload = data.toString();
        execute(
            connection,
            """
            INSERT INTO carrier_routes(carrier_id, scope_id, code, name_vi, name_en, description)
            SELECT c.id, c.scope_id, x.code, x.name_vi, x.name_en,
                'Lịch trình liên tỉnh do dự án xây dựng; kiểm tra lại trước khi nhận khách thực tế.'
            FROM JSON_TABLE(?, '$.routes[*]' COLUMNS (
                carrier_code VARCHAR2(64 CHAR) PATH '$.carrierCode',
                code VARCHAR2(64 CHAR) PATH '$.code',
                name_vi VARCHAR2(120 CHAR) PATH '$.nameVi',
                name_en VARCHAR2(120 CHAR) PATH '$.nameEn'
            )) x
            JOIN carriers c ON c.code = x.carrier_code
            WHERE NOT EXISTS (SELECT 1 FROM carrier_routes r WHERE r.carrier_id = c.id AND r.code = x.code)
            """,
            payload
        );
        execute(
            connection,
            """
            INSERT INTO carrier_route_stops(route_id, carrier_id, scope_id, location_id, stop_order,
                arrival_offset_minutes, departure_offset_minutes, cumulative_fare, pickup_allowed, dropoff_allowed)
            SELECT r.id, r.carrier_id, r.scope_id, l.id, x.stop_order, x.arrival, x.departure, x.fare,
                CASE WHEN x.pickup = 'true' THEN TRUE ELSE FALSE END,
                CASE WHEN x.dropoff = 'true' THEN TRUE ELSE FALSE END
            FROM JSON_TABLE(?, '$.routes[*]' COLUMNS (
                carrier_code VARCHAR2(64 CHAR) PATH '$.carrierCode',
                route_code VARCHAR2(64 CHAR) PATH '$.code',
                NESTED PATH '$.stops[*]' COLUMNS (
                    location_code VARCHAR2(64 CHAR) PATH '$.locationCode',
                    stop_order NUMBER(10) PATH '$.stopOrder',
                    arrival NUMBER(10) PATH '$.arrival',
                    departure NUMBER(10) PATH '$.departure',
                    fare NUMBER(12, 2) PATH '$.fare',
                    pickup VARCHAR2(8 CHAR) PATH '$.pickup',
                    dropoff VARCHAR2(8 CHAR) PATH '$.dropoff'
                )
            )) x
            JOIN carriers c ON c.code = x.carrier_code
            JOIN carrier_routes r ON r.carrier_id = c.id AND r.code = x.route_code
            JOIN category l ON l.type = 'VALUE' AND l.ref_type = 'LOCATION' AND l.code = x.location_code
            WHERE NOT EXISTS (
                SELECT 1 FROM carrier_route_stops s WHERE s.route_id = r.id AND s.stop_order = x.stop_order
            )
            """,
            payload
        );
        execute(
            connection,
            """
            INSERT INTO carrier_trips(carrier_id, scope_id, route_id, vehicle_id, driver_id, driver_user_id,
                code, name_vi, name_en, plate_number, vehicle_type_id, vehicle_type_name_vi,
                vehicle_type_name_en, driver_name, driver_phone, departure_at, end_at, capacity, status,
                operation_note, created_at, updated_at, daily_service)
            WITH cfg AS (
                SELECT JSON(?) AS doc FROM DUAL
            ), prof AS (
                SELECT JSON_VALUE(doc, '$.profile.codePrefix') AS code_prefix,
                    JSON_VALUE(doc, '$.profile.pastDays' RETURNING NUMBER) AS past_days,
                    JSON_VALUE(doc, '$.profile.futureDays' RETURNING NUMBER) AS future_days
                FROM cfg
            ), anchor_row AS (
                SELECT COALESCE(
                    (
                        SELECT MIN(created_at) FROM carrier_trips
                        WHERE code LIKE (SELECT code_prefix FROM prof) || 'R%D%'
                    ),
                    FROM_TZ(CAST(TRUNC(CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh') AS TIMESTAMP)
                        + NUMTODSINTERVAL(8, 'HOUR'), 'Asia/Ho_Chi_Minh')
                ) AS anchor_at
                FROM DUAL
            ), days(day_offset) AS (
                SELECT -60 FROM DUAL
                UNION ALL
                SELECT day_offset + 1 FROM days WHERE day_offset < 90
            ), routes_in AS (
                SELECT x.slot, x.carrier_code, x.code, x.vehicle_code, x.driver_code, x.driver_username,
                    x.interval_days, x.departure_time,
                    COALESCE(x.past_days, p.past_days) AS past_days,
                    COALESCE(x.future_days, p.future_days) AS future_days,
                    COALESCE(x.code_prefix, p.code_prefix) AS profile_prefix,
                    a.anchor_at
                FROM cfg, prof p, anchor_row a,
                JSON_TABLE(cfg.doc, '$.routes[*]' COLUMNS (
                    slot FOR ORDINALITY,
                    carrier_code VARCHAR2(64 CHAR) PATH '$.carrierCode',
                    code VARCHAR2(64 CHAR) PATH '$.code',
                    vehicle_code VARCHAR2(64 CHAR) PATH '$.vehicleCode',
                    driver_code VARCHAR2(64 CHAR) PATH '$.driverCode',
                    driver_username VARCHAR2(32 CHAR) PATH '$.driverUsername',
                    interval_days NUMBER(10) PATH '$.intervalDays',
                    departure_time VARCHAR2(16 CHAR) PATH '$.departureTime',
                    past_days NUMBER(10) PATH '$.pastDays',
                    future_days NUMBER(10) PATH '$.futureDays',
                    code_prefix VARCHAR2(16 CHAR) PATH '$.codePrefix'
                )) x
            ), expanded AS (
                SELECT x.*, d.day_offset,
                    c.id AS carrier_id, c.scope_id, r.id AS route_id, r.name_vi, r.name_en,
                    v.id AS vehicle_id, v.plate_number, v.vehicle_type_id, v.capacity,
                    kind.name AS kind_vi, JSON_VALUE(kind.props, '$.nameEn') AS kind_en,
                    drv.id AS driver_id, drv.name AS driver_name, drv.phone AS driver_phone,
                    u.id AS driver_user_id, dur.minutes AS duration_minutes,
                    CASE WHEN x.departure_time IS NOT NULL
                        THEN FROM_TZ(
                            CAST(TRUNC(c.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh') AS TIMESTAMP)
                                + NUMTODSINTERVAL(d.day_offset, 'DAY')
                                + TO_DSINTERVAL('0 ' || x.departure_time || ':00'),
                            'Asia/Ho_Chi_Minh'
                        )
                        ELSE x.anchor_at + NUMTODSINTERVAL(d.day_offset, 'DAY')
                            + CASE
                                WHEN d.day_offset = 0 AND x.slot = 1 THEN NUMTODSINTERVAL(0, 'MINUTE')
                                WHEN d.day_offset = 0 AND MOD(x.slot, 4) = 2 THEN NUMTODSINTERVAL(-90, 'MINUTE')
                                ELSE NUMTODSINTERVAL(MOD(x.slot, 4) * 45, 'MINUTE')
                            END
                    END AS departure_at
                FROM routes_in x
                JOIN days d ON d.day_offset BETWEEN -x.past_days AND x.future_days
                    AND MOD(d.day_offset, x.interval_days) = 0
                JOIN carriers c ON c.code = x.carrier_code AND c.active AND c.scope_active
                JOIN carrier_routes r ON r.carrier_id = c.id AND r.code = x.code AND r.active
                JOIN carrier_vehicles v ON v.carrier_id = c.id AND v.code = x.vehicle_code AND v.active
                JOIN carrier_drivers drv ON drv.carrier_id = c.id AND drv.code = x.driver_code AND drv.active
                JOIN auth_users u ON u.id = drv.user_id AND u.username = x.driver_username
                    AND u.active AND NOT u.deleted AND NOT u.must_change_password
                JOIN category kind ON kind.id = v.vehicle_type_id AND kind.ref_type = 'VEHICLE_TYPE'
                    AND kind.type = 'VALUE' AND kind.active
                JOIN (
                    SELECT route_id, MAX(departure_offset_minutes) AS minutes, COUNT(*) AS stop_count
                    FROM carrier_route_stops
                    GROUP BY route_id
                ) dur ON dur.route_id = r.id AND dur.stop_count >= 2
                WHERE EXISTS (
                    SELECT 1 FROM auth_user_roles ur
                    JOIN auth_roles role ON role.code = ur.role_code
                    WHERE ur.user_id = u.id AND ur.scope_id = c.scope_id AND ur.active
                        AND role.active AND NOT role.deleted
                )
            ), shaped AS (
                SELECT e.*,
                    e.profile_prefix || 'R' || LPAD(TO_CHAR(e.slot), 2, '0') || 'D' ||
                    CASE WHEN e.departure_time IS NOT NULL
                        THEN TO_CHAR(e.departure_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYYMMDD')
                        ELSE LPAD(TO_CHAR(e.day_offset + 7), 2, '0')
                    END AS trip_code,
                    e.departure_at + NUMTODSINTERVAL(e.duration_minutes, 'MINUTE') AS end_at
                FROM expanded e
            )
            SELECT s.carrier_id, s.scope_id, s.route_id, s.vehicle_id, s.driver_id, s.driver_user_id,
                s.trip_code, s.name_vi, s.name_en, s.plate_number, s.vehicle_type_id, s.kind_vi, s.kind_en,
                s.driver_name, s.driver_phone, s.departure_at, s.end_at, s.capacity,
                CASE WHEN s.departure_time IS NOT NULL THEN CASE
                        WHEN s.end_at <= CURRENT_TIMESTAMP THEN 'COMPLETED'
                        WHEN s.departure_at <= CURRENT_TIMESTAMP THEN 'IN_PROGRESS'
                        ELSE 'OPEN'
                    END
                    WHEN s.day_offset < 0 THEN CASE WHEN MOD(s.day_offset, 5) = 0 THEN 'CANCELLED' ELSE 'COMPLETED' END
                    WHEN s.day_offset = 0 AND MOD(s.slot, 4) = 2 THEN 'IN_PROGRESS'
                    WHEN s.day_offset = 3 AND MOD(s.slot, 4) = 0 THEN 'DRAFT'
                    WHEN s.day_offset = 8 AND MOD(s.slot, 5) = 0 THEN 'CANCELLED'
                    ELSE 'OPEN'
                END,
                CASE WHEN s.departure_time IS NOT NULL
                    THEN 'Lịch cố định theo giờ Việt Nam; có mặt trước giờ khởi hành 20 phút'
                    WHEN s.day_offset = 8 AND MOD(s.slot, 5) = 0
                    THEN 'Hủy lịch chạy do điều chỉnh kế hoạch khai thác'
                    WHEN s.day_offset = 0 AND MOD(s.slot, 4) = 2
                    THEN 'Đã khởi hành, đang phục vụ hành khách'
                    ELSE 'Có mặt tại điểm đón trước giờ khởi hành 20 phút'
                END,
                LEAST(s.departure_at - NUMTODSINTERVAL(3, 'DAY'), CURRENT_TIMESTAMP - NUMTODSINTERVAL(1, 'DAY')),
                LEAST(s.departure_at - NUMTODSINTERVAL(2, 'DAY'), CURRENT_TIMESTAMP - NUMTODSINTERVAL(12, 'HOUR')),
                CASE WHEN s.interval_days = 1 AND s.duration_minutes < 1440 AND s.day_offset = -s.past_days
                    AND (s.departure_time IS NOT NULL OR MOD(s.day_offset, 5) <> 0)
                    THEN TRUE ELSE FALSE END
            FROM shaped s
            WHERE NOT EXISTS (
                SELECT 1 FROM carrier_trips t WHERE t.carrier_id = s.carrier_id AND t.code = s.trip_code
            )
            """,
            payload
        );
        execute(
            connection,
            """
            INSERT INTO trip_stops(trip_id, carrier_id, scope_id, location_id, province_id, stop_order,
                name_vi, name_en, address, latitude, longitude, scheduled_arrival_at, scheduled_departure_at,
                actual_arrival_at, actual_departure_at, cumulative_fare, pickup_allowed, dropoff_allowed)
            SELECT t.id, t.carrier_id, t.scope_id, l.id, w.parent_id, s.stop_order, l.name,
                JSON_VALUE(l.props, '$.nameEn'), JSON_VALUE(l.props, '$.address'),
                JSON_VALUE(l.props, '$.latitude' RETURNING NUMBER),
                JSON_VALUE(l.props, '$.longitude' RETURNING NUMBER),
                t.departure_at + NUMTODSINTERVAL(s.arrival_offset_minutes, 'MINUTE'),
                t.departure_at + NUMTODSINTERVAL(s.departure_offset_minutes, 'MINUTE'),
                CASE WHEN t.status = 'COMPLETED' OR (t.status = 'IN_PROGRESS' AND s.stop_order = 1)
                    THEN t.departure_at + NUMTODSINTERVAL(s.arrival_offset_minutes, 'MINUTE') END,
                CASE WHEN (t.status = 'COMPLETED' AND s.pickup_allowed)
                    OR (t.status = 'IN_PROGRESS' AND s.stop_order = 1)
                    THEN t.departure_at + NUMTODSINTERVAL(s.departure_offset_minutes, 'MINUTE') END,
                s.cumulative_fare, s.pickup_allowed, s.dropoff_allowed
            FROM carrier_trips t
            JOIN carrier_route_stops s ON s.route_id = t.route_id
            JOIN category l ON l.type = 'VALUE' AND l.ref_type = 'LOCATION' AND l.id = s.location_id
            JOIN category w ON w.type = 'VALUE' AND w.ref_type = 'WARD' AND w.id = l.parent_id
            WHERE NOT EXISTS (SELECT 1 FROM trip_stops x WHERE x.trip_id = t.id)
            """,
            null
        );
        execute(
            connection,
            """
            INSERT INTO trip_segments(trip_id, carrier_id, scope_id, segment_order, capacity)
            SELECT t.id, t.carrier_id, t.scope_id, s.stop_order, t.capacity
            FROM carrier_trips t
            JOIN trip_stops s ON s.trip_id = t.id
            WHERE s.stop_order < (SELECT MAX(stop_order) FROM trip_stops WHERE trip_id = t.id)
                AND NOT EXISTS (SELECT 1 FROM trip_segments x WHERE x.trip_id = t.id)
            """,
            null
        );
        execute(
            connection,
            """
            INSERT INTO trip_events(trip_id, carrier_id, scope_id, stop_order, event_type, note, created_at)
            SELECT trip_id, carrier_id, scope_id, stop_order, event_type, note, event_at
            FROM (
                SELECT t.id AS trip_id, t.carrier_id, t.scope_id, CAST(NULL AS NUMBER(10)) AS stop_order,
                    'CREATED' AS event_type, 'Lập kế hoạch chạy tuyến' AS note,
                    LEAST(t.departure_at - NUMTODSINTERVAL(3, 'DAY'), CURRENT_TIMESTAMP - NUMTODSINTERVAL(1, 'DAY'))
                        AS event_at
                FROM carrier_trips t
                WHERE NOT EXISTS (SELECT 1 FROM trip_events x WHERE x.trip_id = t.id)
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, NULL, 'OPENED', 'Công bố lịch và tiếp nhận đặt chỗ',
                    LEAST(t.departure_at - NUMTODSINTERVAL(2, 'DAY'), CURRENT_TIMESTAMP - NUMTODSINTERVAL(12, 'HOUR'))
                FROM carrier_trips t
                WHERE t.status <> 'DRAFT' AND NOT EXISTS (SELECT 1 FROM trip_events x WHERE x.trip_id = t.id)
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, 1, 'STARTED', 'Xác nhận khởi hành tại điểm đầu', t.departure_at
                FROM carrier_trips t
                WHERE t.status IN ('IN_PROGRESS', 'COMPLETED')
                    AND NOT EXISTS (SELECT 1 FROM trip_events x WHERE x.trip_id = t.id)
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, s.stop_order, 'ARRIVED', 'Đến điểm đón trả theo hành trình',
                    s.actual_arrival_at
                FROM carrier_trips t
                JOIN trip_stops s ON s.trip_id = t.id AND s.stop_order > 1 AND s.actual_arrival_at IS NOT NULL
                WHERE NOT EXISTS (SELECT 1 FROM trip_events x WHERE x.trip_id = t.id)
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, s.stop_order, 'DEPARTED', 'Rời điểm, tiếp tục hành trình',
                    s.actual_departure_at
                FROM carrier_trips t
                JOIN trip_stops s ON s.trip_id = t.id AND s.stop_order > 1 AND s.actual_departure_at IS NOT NULL
                WHERE NOT EXISTS (SELECT 1 FROM trip_events x WHERE x.trip_id = t.id)
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, NULL, 'COMPLETED', 'Hoàn tất phục vụ hành khách', t.end_at
                FROM carrier_trips t
                WHERE t.status = 'COMPLETED' AND NOT EXISTS (SELECT 1 FROM trip_events x WHERE x.trip_id = t.id)
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, NULL, 'CANCELLED', 'Điều chỉnh kế hoạch khai thác',
                    LEAST(t.departure_at - NUMTODSINTERVAL(12, 'HOUR'), CURRENT_TIMESTAMP - NUMTODSINTERVAL(3, 'HOUR'))
                FROM carrier_trips t
                WHERE t.status = 'CANCELLED' AND NOT EXISTS (SELECT 1 FROM trip_events x WHERE x.trip_id = t.id)
            )
            """,
            null
        );
        execute(
            connection,
            """
            INSERT INTO bookings(trip_id, carrier_id, scope_id, customer_id, source_code, source_id,
                pickup_stop_id, dropoff_stop_id, pickup_order, dropoff_order, seats, unit_price, total_price,
                contact_name, contact_phone, status, request_key, paid_amount, refunded_amount, created_at, updated_at)
            WITH cfg AS (
                SELECT JSON(?) AS doc FROM DUAL
            ), phone_nums(num) AS (
                SELECT 1 FROM DUAL
                UNION ALL
                SELECT num + 1 FROM phone_nums
                WHERE num < (SELECT JSON_VALUE(doc, '$.profile.phoneBookingsPerTrip' RETURNING NUMBER) FROM cfg)
            ), contacts AS (
                SELECT x.ord - 1 AS idx, x.name, x.phone
                FROM cfg,
                JSON_TABLE(cfg.doc, '$.contacts[*]' COLUMNS (
                    ord FOR ORDINALITY,
                    name VARCHAR2(120 CHAR) PATH '$.name',
                    phone VARCHAR2(32 CHAR) PATH '$.phone'
                )) x
            ), seed_trips AS (
                SELECT t.id, t.carrier_id, t.scope_id, t.code, t.status, t.departure_at, t.end_at
                FROM carrier_trips t
                WHERE t.created_by = 0 AND t.service_source_id IS NULL
            ), open_ranked AS (
                SELECT t.*, ROW_NUMBER() OVER (ORDER BY t.departure_at, t.code) - 1 AS rn
                FROM seed_trips t
                WHERE t.status = 'OPEN' AND t.departure_at > CURRENT_TIMESTAMP + NUMTODSINTERVAL(12, 'HOUR')
            ), done_ranked AS (
                SELECT t.*, ROW_NUMBER() OVER (ORDER BY t.departure_at, t.code) - 1 AS rn
                FROM seed_trips t
                WHERE t.status = 'COMPLETED'
            ), web_customers AS (
                SELECT a.id AS customer_id, x.ord AS num
                FROM cfg,
                JSON_TABLE(cfg.doc, '$.customerUsernames[*]' COLUMNS (
                    ord FOR ORDINALITY,
                    username VARCHAR2(32 CHAR) PATH '$'
                )) x
                JOIN auth_users a ON a.username = x.username AND a.active AND NOT a.deleted
            ), candidates AS (
                SELECT t.id, t.carrier_id, t.scope_id, t.code, t.status, t.departure_at, t.end_at,
                    n.num, CAST(NULL AS NUMBER(19)) AS customer_id, 'PHONE' AS source_code, 'P' || n.num AS kind,
                    CASE WHEN t.status = 'CANCELLED' THEN 'CANCELLED'
                        WHEN n.num = 5 THEN 'CANCELLED'
                        WHEN n.num = 6 THEN 'REJECTED'
                        WHEN t.status = 'COMPLETED' THEN 'COMPLETED'
                        WHEN n.num <= 2 AND t.status <> 'IN_PROGRESS' THEN 'PENDING'
                        ELSE 'CONFIRMED'
                    END AS booking_status
                FROM seed_trips t
                CROSS JOIN phone_nums n
                WHERE t.status <> 'DRAFT'
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, t.code, t.status, t.departure_at, t.end_at,
                    u.num, u.customer_id, 'WEB', 'WA',
                    CASE WHEN MOD(u.num, 2) = 1 THEN 'PENDING' ELSE 'CONFIRMED' END
                FROM web_customers u
                JOIN open_ranked t ON t.rn = MOD(u.num - 1, 12)
                UNION ALL
                SELECT t.id, t.carrier_id, t.scope_id, t.code, t.status, t.departure_at, t.end_at,
                    u.num, u.customer_id, 'WEB', 'WH', 'COMPLETED'
                FROM web_customers u
                JOIN done_ranked t ON t.rn = MOD(u.num - 1, 12)
            ), first_stops AS (
                SELECT id, trip_id, stop_order, cumulative_fare,
                    ROW_NUMBER() OVER (PARTITION BY trip_id ORDER BY stop_order) AS rn
                FROM trip_stops
                WHERE pickup_allowed
            ), last_stops AS (
                SELECT id, trip_id, stop_order, cumulative_fare,
                    ROW_NUMBER() OVER (PARTITION BY trip_id ORDER BY stop_order DESC) AS rn
                FROM trip_stops
                WHERE dropoff_allowed
            ), priced AS (
                SELECT x.*, f.id AS pickup_id, f.stop_order AS pickup_order,
                    l.id AS dropoff_id, l.stop_order AS dropoff_order,
                    l.cumulative_fare - f.cumulative_fare AS unit_price,
                    1 + MOD(x.num, 2) AS seats, c.name AS contact_name, c.phone AS contact_phone,
                    CASE WHEN x.booking_status IN ('CONFIRMED', 'COMPLETED', 'CANCELLED')
                        THEN CASE WHEN MOD(x.num, 2) = 0 THEN 0.5 ELSE 1 END
                        ELSE 0
                    END AS pay_ratio,
                    STANDARD_HASH(x.code || ':' || x.kind || ':' || x.num, 'MD5') AS req_key
                FROM candidates x
                JOIN first_stops f ON f.trip_id = x.id AND f.rn = 1
                JOIN last_stops l ON l.trip_id = x.id AND l.rn = 1
                JOIN contacts c ON c.idx = MOD(x.num - 1, 12)
            )
            SELECT p.id, p.carrier_id, p.scope_id, p.customer_id, p.source_code, src.id,
                p.pickup_id, p.dropoff_id, p.pickup_order, p.dropoff_order, p.seats, p.unit_price,
                p.unit_price * p.seats, p.contact_name, p.contact_phone, p.booking_status, p.req_key,
                ROUND(p.unit_price * p.seats * p.pay_ratio, 2),
                CASE WHEN p.booking_status = 'CANCELLED' AND MOD(p.num, 2) = 1
                    THEN ROUND(p.unit_price * p.seats * p.pay_ratio, 2) ELSE 0 END,
                LEAST(p.departure_at - NUMTODSINTERVAL(36, 'HOUR'), CURRENT_TIMESTAMP - NUMTODSINTERVAL(6, 'HOUR')),
                CASE WHEN p.booking_status = 'COMPLETED' THEN p.end_at
                    ELSE LEAST(p.departure_at - NUMTODSINTERVAL(30, 'HOUR'),
                        CURRENT_TIMESTAMP - NUMTODSINTERVAL(5, 'HOUR'))
                END
            FROM priced p
            JOIN category src ON src.ref_type = 'BOOKING_SOURCE' AND src.type = 'VALUE' AND src.code = p.source_code
            WHERE (p.source_code = 'PHONE' OR p.booking_status = 'COMPLETED' OR NOT EXISTS (
                    SELECT 1 FROM bookings b WHERE b.customer_id = p.customer_id AND b.source_code = 'WEB'
                        AND b.status IN ('PENDING', 'CONFIRMED')
                ))
                AND NOT EXISTS (SELECT 1 FROM bookings b WHERE b.request_key = p.req_key)
            """,
            payload
        );
        execute(
            connection,
            """
            MERGE INTO trip_segments seg
            USING (
                SELECT s.trip_id, s.segment_order, COALESCE(SUM(b.seats), 0) AS occupied_seats
                FROM trip_segments s
                JOIN carrier_trips t ON t.id = s.trip_id AND t.created_by = 0 AND t.service_source_id IS NULL
                LEFT JOIN bookings b ON b.trip_id = s.trip_id AND b.status IN ('CONFIRMED', 'COMPLETED')
                    AND b.pickup_order <= s.segment_order AND b.dropoff_order > s.segment_order
                GROUP BY s.trip_id, s.segment_order
            ) occ
            ON (seg.trip_id = occ.trip_id AND seg.segment_order = occ.segment_order)
            WHEN MATCHED THEN UPDATE SET seg.reserved_seats = occ.occupied_seats
            """,
            null
        );
        execute(
            connection,
            """
            INSERT INTO booking_events(booking_id, trip_id, carrier_id, scope_id, from_status, to_status,
                event_type, amount, note, request_key, created_at)
            SELECT booking_id, trip_id, carrier_id, scope_id, from_state, to_state, kind, amount, note,
                STANDARD_HASH(RAWTOHEX(req_key) || ':' || kind, 'MD5'), event_at
            FROM (
                SELECT b.id AS booking_id, b.trip_id, b.carrier_id, b.scope_id, b.request_key AS req_key,
                    CAST(NULL AS VARCHAR2(16 CHAR)) AS from_state, 'PENDING' AS to_state, 'CREATED' AS kind,
                    0 AS amount, 'Tiếp nhận yêu cầu đặt chỗ' AS note, b.created_at AS event_at
                FROM bookings b
                WHERE NOT EXISTS (SELECT 1 FROM booking_events x WHERE x.booking_id = b.id)
                UNION ALL
                SELECT b.id, b.trip_id, b.carrier_id, b.scope_id, b.request_key,
                    'PENDING', 'CONFIRMED', 'CONFIRMED', 0, 'Xác nhận chỗ theo chặng',
                    b.created_at + NUMTODSINTERVAL(10, 'MINUTE')
                FROM bookings b
                WHERE (b.status IN ('CONFIRMED', 'COMPLETED') OR (b.status = 'CANCELLED' AND b.paid_amount > 0))
                    AND NOT EXISTS (SELECT 1 FROM booking_events x WHERE x.booking_id = b.id)
                UNION ALL
                SELECT b.id, b.trip_id, b.carrier_id, b.scope_id, b.request_key,
                    'CONFIRMED', 'CONFIRMED', 'PAYMENT', b.paid_amount, 'Ghi nhận tiền thực thu',
                    b.created_at + NUMTODSINTERVAL(20, 'MINUTE')
                FROM bookings b
                WHERE b.paid_amount > 0 AND NOT EXISTS (SELECT 1 FROM booking_events x WHERE x.booking_id = b.id)
                UNION ALL
                SELECT b.id, b.trip_id, b.carrier_id, b.scope_id, b.request_key,
                    CASE WHEN b.paid_amount > 0 THEN 'CONFIRMED' ELSE 'PENDING' END,
                    b.status, b.status, 0,
                    CASE WHEN b.status = 'CANCELLED' THEN 'Khách đổi kế hoạch di chuyển'
                        ELSE 'Không tiếp nhận yêu cầu tại thời điểm xử lý' END,
                    b.created_at + NUMTODSINTERVAL(30, 'MINUTE')
                FROM bookings b
                WHERE b.status IN ('CANCELLED', 'REJECTED')
                    AND NOT EXISTS (SELECT 1 FROM booking_events x WHERE x.booking_id = b.id)
                UNION ALL
                SELECT b.id, b.trip_id, b.carrier_id, b.scope_id, b.request_key,
                    'CANCELLED', 'CANCELLED', 'REFUND', b.refunded_amount, 'Hoàn tiền theo yêu cầu hủy',
                    b.created_at + NUMTODSINTERVAL(40, 'MINUTE')
                FROM bookings b
                WHERE b.refunded_amount > 0 AND NOT EXISTS (SELECT 1 FROM booking_events x WHERE x.booking_id = b.id)
                UNION ALL
                SELECT b.id, b.trip_id, b.carrier_id, b.scope_id, b.request_key,
                    'CONFIRMED', 'COMPLETED', 'COMPLETED', 0, 'Đã trả khách tại điểm đến', b.updated_at
                FROM bookings b
                WHERE b.status = 'COMPLETED' AND NOT EXISTS (SELECT 1 FROM booking_events x WHERE x.booking_id = b.id)
            )
            """,
            null
        );
    }

    private static void execute(Connection connection, String sql, String payload) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(sql)) {
            if (payload != null) query.setString(1, payload);
            query.executeUpdate();
        }
    }
}
