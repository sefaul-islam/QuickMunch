package org.example.payment_service.dto;

import org.example.payment_service.enums.PaymentStatus;

public record PaymentCallbackResult(
        String tranId,
        Long orderId,
        PaymentStatus status,
        boolean alreadyProcessed,
        String message
) {
}
