package org.example.delivery_service.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record CreateDeliveryRequest(
        @NotNull @Positive Long orderId,
        @NotBlank String orderNumber,
        @NotBlank String customerId,
        String customerEmail,
        @NotNull @Positive Long restaurantId,
        String pickupAddress,
        @DecimalMin("-90.0") @DecimalMax("90.0") BigDecimal pickupLatitude,
        @DecimalMin("-180.0") @DecimalMax("180.0") BigDecimal pickupLongitude,
        @NotBlank String dropoffAddress,
        String dropoffCity,
        String dropoffPostalCode,
        String recipientName,
        String recipientPhone,
        String deliveryInstructions,
        @DecimalMin("-90.0") @DecimalMax("90.0") BigDecimal dropoffLatitude,
        @DecimalMin("-180.0") @DecimalMax("180.0") BigDecimal dropoffLongitude
) {
}
