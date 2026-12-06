package org.example.delivery_service.dto;

import org.example.delivery_service.enums.DeliveryStatus;
import org.example.delivery_service.enums.VehicleType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record DeliveryTrackingResponse(
        Long deliveryId,
        Long orderId,
        String orderNumber,
        DeliveryStatus status,
        Long riderId,
        String riderName,
        String riderPhone,
        VehicleType riderVehicleType,
        String riderVehiclePlateNumber,
        String pickupAddress,
        BigDecimal pickupLatitude,
        BigDecimal pickupLongitude,
        String dropoffAddress,
        BigDecimal dropoffLatitude,
        BigDecimal dropoffLongitude,
        LocationPointDTO currentRiderLocation,
        Double remainingDistanceKm,
        Integer estimatedEtaMinutes,
        List<LocationPointDTO> routeHistory,
        LocalDateTime updatedAt
) {
}
