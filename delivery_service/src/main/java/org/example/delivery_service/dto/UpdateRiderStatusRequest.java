package org.example.delivery_service.dto;

import jakarta.validation.constraints.NotNull;
import org.example.delivery_service.enums.RiderStatus;

public record UpdateRiderStatusRequest(
        @NotNull(message = "Rider status is required")
        RiderStatus status
) {
}
