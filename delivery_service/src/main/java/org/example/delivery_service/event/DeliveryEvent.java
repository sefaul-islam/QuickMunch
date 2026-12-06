package org.example.delivery_service.event;

import org.example.delivery_service.enums.DeliveryStatus;

import java.time.LocalDateTime;
import java.util.UUID;

public record DeliveryEvent(
        UUID eventId,
        Long deliveryId,
        Long orderId,
        String orderNumber,
        String customerId,
        String customerEmail,
        Long restaurantId,
        Long riderId,
        String riderName,
        String riderPhone,
        DeliveryStatus status,
        String eventType,
        String reason,
        LocalDateTime occurredAt
) {
}
