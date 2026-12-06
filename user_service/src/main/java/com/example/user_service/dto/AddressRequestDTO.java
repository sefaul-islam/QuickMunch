package com.example.user_service.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record AddressRequestDTO(

        @Size(max = 30, message = "Label must not exceed 30 characters")
        String label,

        @NotBlank(message = "Street is required")
        String street,

        @NotBlank(message = "City is required")
        @Size(max = 100, message = "City must not exceed 100 characters")
        String city,

        @Size(max = 100, message = "State must not exceed 100 characters")
        String state,

        @Size(max = 20, message = "Zip code must not exceed 20 characters")
        String zipCode,

        @Size(max = 100, message = "Country must not exceed 100 characters")
        String country,

        @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        BigDecimal latitude,

        @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        BigDecimal longitude
) {
    public AddressRequestDTO(
            String label,
            String street,
            String city,
            String state,
            String zipCode,
            String country
    ) {
        this(label, street, city, state, zipCode, country, null, null);
    }
}
