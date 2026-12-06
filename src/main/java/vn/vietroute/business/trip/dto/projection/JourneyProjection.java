package vn.vietroute.business.trip.dto.projection;

import java.math.BigDecimal;

/** Projection tìm chuyến/chi tiết công khai, không chứa dữ liệu riêng của tài xế hoặc khách. */
public interface JourneyProjection {
    long getId();

    String getCode();

    long getCarrierId();

    String getCarrierName();

    String getVehicleTypeNameVi();

    String getVehicleTypeNameEn();

    long getPickupStopId();

    long getDropoffStopId();

    String getPickupNameVi();

    String getPickupNameEn();

    String getDropoffNameVi();

    String getDropoffNameEn();

    Object getPickupAt();

    Object getDropoffAt();

    BigDecimal getUnitPrice();

    int getAvailableSeats();

    String getStatus();

    String getCarrierPhone();

    String getNameVi();

    String getNameEn();

    String getPlateNumber();

    Object getDepartureAt();

    Object getEndAt();

    String getOperationNote();
}
