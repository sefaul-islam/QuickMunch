package org.example.delivery_service.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record UpdateRiderLocationRequest(
        @NotNull(message = "Latitude is required")
        @DecimalMin(value = "-90.0", message = "Latitude must be >= -90")
        @DecimalMax(value = "90.0", message = "Latitude must be <= 90")
        BigDecimal latitude,

        @NotNull(message = "Longitude is required")
        @DecimalMin(value = "-180.0", message = "Longitude must be >= -180")
        @DecimalMax(value = "180.0", message = "Longitude must be <= 180")
        BigDecimal longitude,

        @DecimalMin(value = "0.0", message = "Heading must be >= 0")
        @DecimalMax(value = "360.0", message = "Heading must be <= 360")
        Double heading,

        @PositiveOrZero(message = "Speed must be >= 0")
        Double speedKmh,

        @PositiveOrZero(message = "Accuracy must be >= 0")
        Double accuracyMeters
) {
}
