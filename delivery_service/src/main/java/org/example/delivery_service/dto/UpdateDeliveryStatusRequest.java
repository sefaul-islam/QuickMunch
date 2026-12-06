package org.example.delivery_service.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.example.delivery_service.enums.DeliveryStatus;

public record UpdateDeliveryStatusRequest(
        @NotNull(message = "Delivery status is required")
        DeliveryStatus status,

        @Size(max = 500, message = "Cancellation reason must not exceed 500 characters")
        String reason
) {
}
