package org.example.payment_service.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record InitiatePaymentRequest(
        @NotNull(message = "Order ID is required")
        @Positive(message = "Order ID must be positive")
        Long orderId,

        @Size(max = 128, message = "Idempotency key must not exceed 128 characters")
        String idempotencyKey,

        @Size(max = 100, message = "Customer name must not exceed 100 characters")
        String customerName,

        @Size(max = 30, message = "Customer phone must not exceed 30 characters")
        String customerPhone,

        @Size(max = 255, message = "Customer address must not exceed 255 characters")
        String customerAddress,

        @Size(max = 100, message = "Customer city must not exceed 100 characters")
        String customerCity,

        @Size(max = 60, message = "Customer country must not exceed 60 characters")
        String customerCountry
) {
}
