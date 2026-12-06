package com.example.order_service.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

public record DeliveryAddressDTO(
        String label,

        @NotBlank(message = "Street is required")
        String street,

        @NotBlank(message = "City is required")
        String city,

        String state,

        @NotBlank(message = "Postal code is required")
        String postalCode,

        String country,
        String recipientName,

        @NotBlank(message = "Recipient phone number is required")
        String recipientPhoneNumber,

        String deliveryInstructions,

        @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        BigDecimal latitude,

        @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        BigDecimal longitude
) {
    public DeliveryAddressDTO(
            String label,
            String street,
            String city,
            String state,
            String postalCode,
            String country,
            String recipientName,
            String recipientPhoneNumber,
            String deliveryInstructions
    ) {
        this(
                label,
                street,
                city,
                state,
                postalCode,
                country,
                recipientName,
                recipientPhoneNumber,
                deliveryInstructions,
                null,
                null
        );
    }
}
