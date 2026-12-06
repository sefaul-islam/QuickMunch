package org.example.delivery_service.dto;

import org.example.delivery_service.enums.VehicleType;

import java.math.BigDecimal;

public record NearbyRiderResponse(
        Long riderId,
        String fullName,
        String phoneNumber,
        VehicleType vehicleType,
        BigDecimal latitude,
        BigDecimal longitude,
        double distanceKm
) {
}
