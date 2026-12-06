package org.example.payment_service.dto;

import org.example.payment_service.enums.PaymentProvider;
import org.example.payment_service.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponse(
        Long paymentId,
        Long orderId,
        String orderNumber,
        String tranId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        PaymentProvider provider,
        String cardType,
        String cardBrand,
        String bankTranId,
        String failureReason,
        LocalDateTime validatedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
