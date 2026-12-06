package org.example.delivery_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.example.delivery_service.enums.VehicleType;

public record UpsertRiderProfileRequest(
        @NotBlank(message = "Full name is required")
        @Size(max = 120, message = "Full name must not exceed 120 characters")
        String fullName,

        @NotBlank(message = "Phone number is required")
        @Size(max = 30, message = "Phone number must not exceed 30 characters")
        String phoneNumber,

        @NotNull(message = "Vehicle type is required")
        VehicleType vehicleType,

        @Size(max = 40, message = "Vehicle plate number must not exceed 40 characters")
        String vehiclePlateNumber
) {
}
