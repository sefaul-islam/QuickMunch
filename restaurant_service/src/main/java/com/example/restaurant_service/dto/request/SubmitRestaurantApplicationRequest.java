package com.example.restaurant_service.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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
        String logoObjectKey
) {
}
