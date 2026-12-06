package org.example.delivery_service.dto;

import org.example.delivery_service.enums.DeliveryStatus;
import org.example.delivery_service.enums.VehicleType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DeliveryResponse(
        Long id,
        Long orderId,
        String orderNumber,
        String customerId,
        Long restaurantId,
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
        String dropoffCity,
        String dropoffPostalCode,
        String recipientName,
        String recipientPhone,
        String deliveryInstructions,
        BigDecimal dropoffLatitude,
        BigDecimal dropoffLongitude,
        Double estimatedDistanceKm,
        Integer estimatedEtaMinutes,
        LocalDateTime assignedAt,
        LocalDateTime pickedUpAt,
        LocalDateTime deliveredAt,
        LocalDateTime cancelledAt,
        String cancellationReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
