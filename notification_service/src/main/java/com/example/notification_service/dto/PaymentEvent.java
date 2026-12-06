package com.example.notification_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentEvent(
        UUID eventId,
        Long paymentId,
        Long orderId,
        String orderNumber,
        String userId,
        String customerEmail,
        String tranId,
        BigDecimal amount,
        String currency,
        String status,
        String eventType,
        String failureReason,
        LocalDateTime occurredAt
) {
}
