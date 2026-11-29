package com.example.restaurant_service.dto.request;

import com.example.restaurant_service.enums.ApplicationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateApplicationStatusRequest(

        @NotNull(message = "Target status is required")
        ApplicationStatus status,

        @Size(max = 500, message = "Rejection reason must not exceed 500 characters")
        String rejectionReason
) {
}
