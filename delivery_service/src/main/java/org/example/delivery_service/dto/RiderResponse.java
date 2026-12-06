package org.example.delivery_service.dto;

import org.example.delivery_service.enums.RiderStatus;
import org.example.delivery_service.enums.VehicleType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RiderResponse(
        Long id,
        String userId,
        String fullName,
        String phoneNumber,
        VehicleType vehicleType,
        String vehiclePlateNumber,
        RiderStatus status,
        boolean verified,
        BigDecimal currentLatitude,
        BigDecimal currentLongitude,
        Double currentHeading,
        Double currentSpeedKmh,
        LocalDateTime lastLocationAt,
        int totalDeliveries,
        LocalDateTime createdAt
) {
}
