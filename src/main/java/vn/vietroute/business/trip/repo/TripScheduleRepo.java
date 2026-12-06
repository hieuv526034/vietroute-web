package vn.vietroute.business.trip.repo;

import static vn.vietroute.common.base.BaseRepository.column;
import static vn.vietroute.common.base.BaseRepository.instantValue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.vietroute.business.trip.entity.Trip;
import vn.vietroute.common.constant.ApplicationConstants.Business;

/** Sinh chuyến theo tập từ lịch đã được điều hành duyệt; snapshot và chỗ độc lập theo ngày. */
@Transactional(propagation = Propagation.MANDATORY)
public interface TripScheduleRepo extends Repository<Trip, Long> {
    @Query(
        value = "SELECT 1 FROM (SELECT PG_ADVISORY_XACT_LOCK(HASHTEXT(CURRENT_SCHEMA()), 836120)) guard",
        nativeQuery = true
    )
    int lockSchedule();

    @Query(
        value = "SELECT v.id FROM {h-schema}carrier_vehicles v WHERE EXISTS (SELECT 1 FROM {h-schema}carrier_trips t WHERE t.daily_service AND t.vehicle_id = v.id) ORDER BY v.id FOR UPDATE",
        nativeQuery = true
    )
    List<Long> lockVehicles();

    @Query(
        value = "SELECT d.id FROM {h-schema}carrier_drivers d WHERE EXISTS (SELECT 1 FROM {h-schema}carrier_trips t WHERE t.daily_service AND t.driver_id = d.id) ORDER BY d.id FOR UPDATE",
        nativeQuery = true
    )
    List<Long> lockDrivers();

    @Query(
        value = """
        SELECT other.departure_at, other.end_at
        FROM {h-schema}carrier_trips other
        WHERE other.daily_service AND other.id <> :id
            AND (other.vehicle_id = :vehicle OR other.driver_id = :driver OR other.driver_user_id = :driverUser)
        """,
        nativeQuery = true
    )
    List<Map<String, Object>> otherDailyWindows(long id, long vehicle, long driver, long driverUser);

    default boolean conflicts(long id, long vehicle, long driver, long driverUser, Instant startAt, Instant endAt) {
        ZoneId zone = ZoneId.of(Business.TIME_ZONE);
        LocalDate anchor = LocalDate.of(2000, 1, 2);
        LocalDateTime targetStart = LocalDateTime.of(anchor, startAt.atZone(zone).toLocalTime());
        LocalDateTime targetEnd = targetStart.plus(Duration.between(startAt, endAt));
        for (Map<String, Object> row : otherDailyWindows(id, vehicle, driver, driverUser)) {
            Instant otherDep = instantValue(column(row, "departure_at"));
            Instant otherEnd = instantValue(column(row, "end_at"));
            Duration otherDuration = Duration.between(otherDep, otherEnd);
            LocalTime otherTime = otherDep.atZone(zone).toLocalTime();
            for (int shift = -1; shift <= 1; shift++) {
                LocalDateTime otherStart = LocalDateTime.of(anchor.plusDays(shift), otherTime);
                LocalDateTime otherFinish = otherStart.plus(otherDuration);
                if (targetStart.isBefore(otherFinish) && targetEnd.isAfter(otherStart)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Modifying
    @Query(
        value = "UPDATE {h-schema}carrier_trips SET daily_service = :enabled, version = version + 1, updated_at = CURRENT_TIMESTAMP, updated_by = :actor WHERE id = :id AND version = :version",
        nativeQuery = true
    )
    int setDaily(long id, long version, boolean enabled, long actor);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        INSERT INTO {h-schema}carrier_trips(carrier_id, scope_id, route_id, vehicle_id, driver_id, driver_user_id,
            code, name_vi, name_en, plate_number, vehicle_type_id, vehicle_type_name_vi, vehicle_type_name_en,
            driver_name, driver_phone, departure_at, end_at, capacity, status, service_source_id, created_by, updated_by)
        WITH RECURSIVE days(day_offset) AS (
            SELECT 0
            UNION ALL
            SELECT day_offset + 1
            FROM days
            WHERE day_offset < :maxOffset
        ), sources AS (
            SELECT t.id, t.carrier_id, t.scope_id, t.route_id, t.vehicle_id, t.driver_id, t.driver_user_id,
                t.name_vi, t.name_en, t.plate_number, t.vehicle_type_id, t.vehicle_type_name_vi, t.vehicle_type_name_en,
                t.driver_name, t.driver_phone, t.departure_at, t.end_at, t.capacity
            FROM {h-schema}carrier_trips t
            JOIN {h-schema}carriers c ON c.id = t.carrier_id AND c.scope_id = t.scope_id AND c.active AND c.scope_active
            JOIN {h-schema}carrier_routes r ON r.id = t.route_id AND r.active
            JOIN {h-schema}carrier_vehicles v ON v.id = t.vehicle_id AND v.active AND v.capacity >= t.capacity
            JOIN {h-schema}category vt ON vt.id = v.vehicle_type_id AND vt.active
            JOIN {h-schema}carrier_drivers d ON d.id = t.driver_id AND d.active AND d.user_id = t.driver_user_id
            JOIN {h-schema}auth_users u ON u.id = d.user_id AND u.active AND NOT u.deleted
                AND NOT u.activation_pending AND NOT u.must_change_password
            WHERE t.daily_service AND EXISTS (
                SELECT 1 FROM {h-schema}trip_events e WHERE e.trip_id = t.id AND e.event_type = 'OPENED'
            ) AND EXISTS (
                SELECT 1 FROM {h-schema}auth_user_roles ur
                JOIN {h-schema}auth_roles ar ON ar.code = ur.role_code AND ar.active AND NOT ar.deleted
                JOIN {h-schema}auth_user_roles global_role ON global_role.user_id = ur.user_id
                    AND global_role.role_code = ur.role_code AND global_role.scope_id = 0 AND global_role.active
                WHERE ur.user_id = u.id AND ur.scope_id = t.scope_id AND ur.active
            ) AND NOT EXISTS (
                SELECT 1 FROM {h-schema}trip_stops st
                JOIN {h-schema}category l ON l.id = st.location_id
                JOIN {h-schema}category w ON w.id = l.parent_id
                JOIN {h-schema}category p ON p.id = st.province_id
                WHERE st.trip_id = t.id AND (NOT l.active OR NOT w.active OR NOT p.active)
            )
        ), candidates AS (
            SELECT s.id, s.carrier_id, s.scope_id, s.route_id, s.vehicle_id, s.driver_id, s.driver_user_id,
                s.name_vi, s.name_en, s.plate_number, s.vehicle_type_id, s.vehicle_type_name_vi, s.vehicle_type_name_en,
                s.driver_name, s.driver_phone, s.departure_at, s.end_at, s.capacity,
                CAST(:fromAt AS TIMESTAMP WITH TIME ZONE) + d.day_offset * INTERVAL '1' DAY
                    + EXTRACT(HOUR FROM (s.departure_at AT TIME ZONE 'Asia/Ho_Chi_Minh')) * INTERVAL '1' HOUR
                    + EXTRACT(MINUTE FROM (s.departure_at AT TIME ZONE 'Asia/Ho_Chi_Minh')) * INTERVAL '1' MINUTE
                    + EXTRACT(SECOND FROM (s.departure_at AT TIME ZONE 'Asia/Ho_Chi_Minh')) * INTERVAL '1' SECOND
                    AS starts
            FROM sources s
            CROSS JOIN days d
        )
        SELECT s.carrier_id, s.scope_id, s.route_id, s.vehicle_id, s.driver_id, s.driver_user_id,
            'D' || s.id || 'T' || TO_CHAR(s.starts AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYYMMDD'),
            s.name_vi, s.name_en, s.plate_number, s.vehicle_type_id, s.vehicle_type_name_vi, s.vehicle_type_name_en,
            s.driver_name, s.driver_phone, s.starts, s.starts + (s.end_at - s.departure_at), s.capacity, 'OPEN',
            s.id, 0, 0
        FROM candidates s
        WHERE s.starts > CURRENT_TIMESTAMP AND s.starts > s.departure_at
            AND NOT EXISTS (
                SELECT 1 FROM {h-schema}carrier_trips existing
                WHERE (existing.service_source_id = s.id AND existing.departure_at = s.starts)
                    OR (existing.carrier_id = s.carrier_id
                        AND existing.code = 'D' || s.id || 'T' || TO_CHAR(s.starts AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYYMMDD'))
                    OR ((existing.route_id = s.route_id AND existing.departure_at = s.starts
                            OR existing.status IN ('OPEN', 'IN_PROGRESS'))
                        AND (existing.vehicle_id = s.vehicle_id OR existing.driver_id = s.driver_id
                            OR existing.driver_user_id = s.driver_user_id)
                        AND existing.departure_at < s.starts + (s.end_at - s.departure_at)
                        AND existing.end_at > s.starts)
            )
        """,
        nativeQuery = true
    )
    int insertGeneratedTrips(Instant fromAt, int maxOffset);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        INSERT INTO {h-schema}trip_stops(trip_id, carrier_id, scope_id, location_id, province_id, stop_order,
            name_vi, name_en, address, latitude, longitude, scheduled_arrival_at, scheduled_departure_at,
            cumulative_fare, pickup_allowed, dropoff_allowed, created_by, updated_by)
        SELECT i.id, i.carrier_id, i.scope_id, st.location_id, st.province_id, st.stop_order,
            st.name_vi, st.name_en, st.address, st.latitude, st.longitude,
            i.departure_at + (st.scheduled_arrival_at - s.departure_at),
            i.departure_at + (st.scheduled_departure_at - s.departure_at),
            st.cumulative_fare, st.pickup_allowed, st.dropoff_allowed, 0, 0
        FROM {h-schema}carrier_trips i
        JOIN {h-schema}carrier_trips s ON s.id = i.service_source_id
        JOIN {h-schema}trip_stops st ON st.trip_id = s.id
        WHERE i.service_source_id IS NOT NULL
            AND i.departure_at >= :fromAt AND i.departure_at < :toAt
            AND NOT EXISTS (SELECT 1 FROM {h-schema}trip_stops x WHERE x.trip_id = i.id)
        """,
        nativeQuery = true
    )
    int insertGeneratedStops(Instant fromAt, Instant toAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        INSERT INTO {h-schema}trip_segments(trip_id, carrier_id, scope_id, segment_order, capacity, updated_by)
        SELECT i.id, i.carrier_id, i.scope_id, seg.segment_order, i.capacity, 0
        FROM {h-schema}carrier_trips i
        JOIN {h-schema}trip_segments seg ON seg.trip_id = i.service_source_id
        WHERE i.service_source_id IS NOT NULL
            AND i.departure_at >= :fromAt AND i.departure_at < :toAt
            AND NOT EXISTS (SELECT 1 FROM {h-schema}trip_segments x WHERE x.trip_id = i.id)
        """,
        nativeQuery = true
    )
    int insertGeneratedSegments(Instant fromAt, Instant toAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        INSERT INTO {h-schema}trip_events(trip_id, carrier_id, scope_id, event_type, note, created_by)
        SELECT i.id, i.carrier_id, i.scope_id, ev.kind, 'Lịch chạy hằng ngày', 0
        FROM {h-schema}carrier_trips i
        CROSS JOIN (
            SELECT 'CREATED' AS kind
            UNION ALL
            SELECT 'OPENED' AS kind
        ) ev
        WHERE i.service_source_id IS NOT NULL
            AND i.departure_at >= :fromAt AND i.departure_at < :toAt
            AND NOT EXISTS (SELECT 1 FROM {h-schema}trip_events x WHERE x.trip_id = i.id)
        """,
        nativeQuery = true
    )
    int insertGeneratedEvents(Instant fromAt, Instant toAt);

    /** Sinh chuyến hằng ngày theo tập hoàn toàn bằng SQL native (không vòng lặp query/save). */
    default long materialize(Instant fromAt, Instant toAt) {
        ZoneId zone = ZoneId.of(Business.TIME_ZONE);
        LocalDate startDay = fromAt.atZone(zone).toLocalDate();
        LocalDate endDayExclusive = toAt.atZone(zone).toLocalDate();
        long daySpan = ChronoUnit.DAYS.between(startDay, endDayExclusive);
        if (daySpan <= 0) return 0;
        int inserted = insertGeneratedTrips(fromAt, (int) (daySpan - 1));
        if (inserted > 0) {
            insertGeneratedStops(fromAt, toAt);
            insertGeneratedSegments(fromAt, toAt);
            insertGeneratedEvents(fromAt, toAt);
        }
        return inserted;
    }
}
