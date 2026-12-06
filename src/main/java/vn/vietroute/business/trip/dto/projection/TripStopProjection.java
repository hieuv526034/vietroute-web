package vn.vietroute.business.trip.dto.projection;

import java.math.BigDecimal;

/** Snapshot điểm chuyến, giờ UTC và giá cộng dồn; query chỉ đọc cột cần dùng. */
public interface TripStopProjection {
    long getId();

    long getLocationId();

    long getProvinceId();

    int getStopOrder();

    String getNameVi();

    String getNameEn();

    String getAddress();

    BigDecimal getLatitude();

    BigDecimal getLongitude();

    Object getScheduledArrivalAt();

    Object getScheduledDepartureAt();

    Object getActualArrivalAt();

    Object getActualDepartureAt();

    BigDecimal getCumulativeFare();

    boolean getPickupAllowed();

    boolean getDropoffAllowed();
}
