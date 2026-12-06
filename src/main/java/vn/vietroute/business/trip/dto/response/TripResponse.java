package vn.vietroute.business.trip.dto.response;

import static vn.vietroute.common.base.BaseRepository.booleanValue;
import static vn.vietroute.common.base.BaseRepository.column;
import static vn.vietroute.common.base.BaseRepository.instantValue;
import static vn.vietroute.common.base.BaseRepository.intValue;
import static vn.vietroute.common.base.BaseRepository.longValue;
import static vn.vietroute.common.base.BaseRepository.nonNullStringValue;
import static vn.vietroute.common.base.BaseRepository.nullableLongValue;
import static vn.vietroute.common.base.BaseRepository.stringValue;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.vietroute.business.trip.constant.TripStatus;

/** Projection staff sau kiểm scope; API công khai sẽ dùng projection riêng. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class TripResponse {

    @Schema(description = "ID chuyến")
    private long id;

    @Schema(description = "ID nhà xe")
    private long carrierId;

    @Schema(description = "Scope DB")
    private long scopeId;

    @Schema(description = "Tên nhà xe")
    private String carrierName;

    @Schema(description = "Điện thoại nhà xe")
    private String carrierPhone;

    @Schema(description = "ID mẫu tuyến")
    private long routeId;

    @Schema(description = "Mã chuyến")
    private String code;

    @Schema(description = "Tên Việt snapshot")
    private String nameVi;

    @Schema(description = "Tên Anh snapshot")
    private String nameEn;

    @Schema(description = "ID xe")
    private long vehicleId;

    @Schema(description = "Biển số snapshot")
    private String plateNumber;

    @Schema(description = "ID loại xe")
    private long vehicleTypeId;

    @Schema(description = "Tên loại xe Việt snapshot")
    private String vehicleTypeNameVi;

    @Schema(description = "Tên loại xe Anh snapshot")
    private String vehicleTypeNameEn;

    @Schema(description = "ID hồ sơ lái xe")
    private long driverId;

    @Schema(description = "ID account lái xe đã phân công")
    private long driverUserId;

    @Schema(description = "Tên tài xế snapshot")
    private String driverName;

    @Schema(description = "Điện thoại tài xế snapshot")
    private String driverPhone;

    @Schema(description = "Mốc đầu UTC")
    private Instant departureAt;

    @Schema(description = "Mốc cuối UTC")
    private Instant endAt;

    @Schema(description = "Số chỗ bán")
    private int capacity;

    @Schema(description = "Trạng thái chuyến")
    private TripStatus status;

    @Schema(description = "Chuyến nguồn đang sinh lịch chạy hằng ngày")
    private boolean dailyService;

    @Schema(description = "ID chuyến nguồn nếu sinh theo lịch cố định")
    private Long serviceSourceId;

    @Schema(description = "Thông báo vận hành")
    private String operationNote;

    @Schema(description = "Version")
    private long version;

    @Schema(description = "Có quyền UPDATE scoped, backend luôn kiểm lại")
    private boolean canUpdate;

    @Schema(description = "Điểm snapshot khi đọc chi tiết")
    private List<TripStopResponse> stops;

    @Schema(description = "Sự kiện vận hành mới nhất, tối đa 100")
    private List<TripEventResponse> events;

    /** Ánh xạ projection native; chỉ gọi sau kiểm quyền và phạm vi tại Repo. */
    public static TripResponse from(
        Map<String, Object> row,
        List<TripStopResponse> stops,
        List<TripEventResponse> events
    ) {
        return new TripResponse(
            longValue(column(row, "id")),
            longValue(column(row, "carrier_id")),
            longValue(column(row, "scope_id")),
            stringValue(column(row, "carrier_name")),
            stringValue(column(row, "carrier_phone")),
            longValue(column(row, "route_id")),
            stringValue(column(row, "code")),
            stringValue(column(row, "name_vi")),
            stringValue(column(row, "name_en")),
            longValue(column(row, "vehicle_id")),
            stringValue(column(row, "plate_number")),
            longValue(column(row, "vehicle_type_id")),
            stringValue(column(row, "vehicle_type_name_vi")),
            stringValue(column(row, "vehicle_type_name_en")),
            longValue(column(row, "driver_id")),
            longValue(column(row, "driver_user_id")),
            stringValue(column(row, "driver_name")),
            stringValue(column(row, "driver_phone")),
            instantValue(column(row, "departure_at")),
            instantValue(column(row, "end_at")),
            intValue(column(row, "capacity")),
            TripStatus.valueOf(stringValue(column(row, "status"))),
            booleanValue(column(row, "daily_service")),
            nullableLongValue(column(row, "service_source_id")),
            nonNullStringValue(column(row, "operation_note")),
            longValue(column(row, "version")),
            booleanValue(column(row, "can_update")),
            stops,
            events
        );
    }
}
