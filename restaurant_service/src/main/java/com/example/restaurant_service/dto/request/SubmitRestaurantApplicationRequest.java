package com.example.restaurant_service.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record SubmitRestaurantApplicationRequest(

        @NotBlank(message = "Restaurant name is required")
        @Size(min = 2, max = 100, message = "Restaurant name must be between 2 and 100 characters")
        String restaurantName,

        @Size(max = 500, message = "Description must not exceed 500 characters")
        String description,

        @NotBlank(message = "Address is required")
        @Size(max = 255, message = "Address must not exceed 255 characters")
        String address,

        @NotBlank(message = "Contact number is required")
        @Size(max = 20, message = "Contact number must not exceed 20 characters")
        @Pattern(regexp = "^[+]?[0-9\\s\\-()]{7,20}$", message = "Invalid contact number format")
        String contactNumber,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Size(max = 150, message = "Email must not exceed 150 characters")
        String email,

        @NotBlank(message = "Cuisine type is required")
        @Size(max = 80, message = "Cuisine type must not exceed 80 characters")
        String cuisineType,

        @Size(max = 512, message = "Logo object key must not exceed 512 characters")
        String logoObjectKey,

        @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        BigDecimal latitude,

        @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        BigDecimal longitude
) {
    public SubmitRestaurantApplicationRequest(
            String restaurantName,
            String description,
            String address,
            String contactNumber,
            String email,
            String cuisineType,
            String logoObjectKey
    ) {
        this(restaurantName, description, address, contactNumber, email, cuisineType, logoObjectKey, null, null);
    }
}
