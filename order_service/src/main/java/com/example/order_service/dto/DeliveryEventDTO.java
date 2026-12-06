package com.example.order_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DeliveryEventDTO(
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
        String status,
        String eventType,
        String reason,
        LocalDateTime occurredAt
) {
}
