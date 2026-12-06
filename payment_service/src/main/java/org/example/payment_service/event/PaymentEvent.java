package org.example.payment_service.event;

import org.example.payment_service.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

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
        PaymentStatus status,
        String eventType,
        String failureReason,
        LocalDateTime occurredAt
) {
}
