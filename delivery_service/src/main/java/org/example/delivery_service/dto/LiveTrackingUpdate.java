package org.example.delivery_service.dto;

import org.example.delivery_service.enums.DeliveryStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record LiveTrackingUpdate(
        String eventType,
        Long deliveryId,
        Long orderId,
        String orderNumber,
        DeliveryStatus status,
        Long riderId,
        BigDecimal latitude,
        BigDecimal longitude,
        Double heading,
        Double speedKmh,
        Double accuracyMeters,
        Double remainingDistanceKm,
        Integer estimatedEtaMinutes,
        LocalDateTime timestamp
) {
}
