package vn.vietroute.business.trip.repo.custom;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.vietroute.business.trip.dto.projection.TripSegmentProjection;
import vn.vietroute.business.trip.repo.TripSegmentRepo;
import vn.vietroute.common.constant.ErrorCode;
import vn.vietroute.common.validation.BusinessRules;

/**
 * SQL ghi batch theo tập; caller sở hữu transaction/connection và quyền nghiệp vụ.
 */
@Repository
@RequiredArgsConstructor
public class TripSegmentCustomRepo {

    private final TripSegmentRepo queries;

    /**
     * Caller đã khóa trip và booking; khóa chặng tăng dần trước cập nhật batch.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseTrip(Connection connection, long tripId, long actor) throws SQLException {
        List<TripSegmentProjection> needed = queries.cancellationRows(tripId);
        if (needed.isEmpty()) return;
        List<Integer> orders = new ArrayList<>();
        List<Long> seats = new ArrayList<>();
        List<Long> changes = new ArrayList<>();
        for (TripSegmentProjection row : needed) {
            orders.add(row.getSegmentOrder());
            seats.add(row.getSeatsToRelease());
            changes.add(row.getVersionChanges());
        }
        List<TripSegmentProjection> locked = queries.releaseRows(tripId, orders);
        BusinessRules.require(locked.size() == orders.size(), ErrorCode.BOOKING_INVALID);
        for (int index = 0; index < locked.size(); index++) {
            TripSegmentProjection row = locked.get(index);
            BusinessRules.require(row.getSegmentOrder() == orders.get(index), ErrorCode.BOOKING_INVALID);
            BusinessRules.require(row.getReservedSeats() >= seats.get(index), ErrorCode.BOOKING_CAPACITY);
        }
        writeRelease(connection, tripId, actor, orders, seats, changes);
    }

    /**
     * Khởi tạo toàn bộ chặng bằng một batch, caller đã tạo và khóa chuyến.
     */
    public void insertBatch(
        Connection connection,
        long id,
        long carrierId,
        long scopeId,
        int stopCount,
        int capacity,
        long actor
    ) throws SQLException {
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                INSERT INTO trip_segments(trip_id, carrier_id, scope_id, segment_order, capacity, updated_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """
            )
        ) {
            for (int order = 1; order < stopCount; order++) {
                query.setLong(1, id);
                query.setLong(2, carrierId);
                query.setLong(3, scopeId);
                query.setInt(4, order);
                query.setInt(5, capacity);
                query.setLong(6, actor);
                query.addBatch();
            }
            query.executeBatch();
        }
    }

    /**
     * Cập nhật sức chứa theo tập sau khi caller kiểm mức giữ chỗ và khóa đủ chặng.
     */
    public void updateCapacity(Connection connection, long id, int capacity, long actor) throws SQLException {
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                UPDATE trip_segments
                SET capacity = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP, version = version + 1
                WHERE trip_id = ?
                """
            )
        ) {
            query.setInt(1, capacity);
            query.setLong(2, actor);
            query.setLong(3, id);
            query.executeUpdate();
        }
    }

    private void writeRelease(
        Connection connection,
        long tripId,
        long actor,
        List<Integer> orders,
        List<Long> seats,
        List<Long> changes
    ) throws SQLException {
        try (
            PreparedStatement query = connection.prepareStatement(
                """
                UPDATE trip_segments
                SET reserved_seats = reserved_seats - ?, version = version + ?,
                    updated_by = ?, updated_at = CURRENT_TIMESTAMP
                WHERE trip_id = ? AND segment_order = ?
                """
            )
        ) {
            for (int index = 0; index < orders.size(); index++) {
                query.setLong(1, seats.get(index));
                query.setLong(2, changes.get(index));
                query.setLong(3, actor);
                query.setLong(4, tripId);
                query.setInt(5, orders.get(index));
                query.addBatch();
            }
            int[] updated = query.executeBatch();
            BusinessRules.require(updated.length == orders.size(), ErrorCode.BOOKING_INVALID);
            for (int count : updated) {
                BusinessRules.require(
                    count == 1 || count == PreparedStatement.SUCCESS_NO_INFO,
                    ErrorCode.BOOKING_INVALID
                );
            }
        }
    }
}
