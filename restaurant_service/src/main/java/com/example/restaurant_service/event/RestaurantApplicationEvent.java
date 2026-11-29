package com.example.restaurant_service.event;

import com.example.restaurant_service.enums.ApplicationStatus;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

public record RestaurantApplicationEvent(
        UUID eventId,
        Long applicationId,
        String applicantId,
        Long restaurantId,
        ApplicationStatus status,
        String eventType,
        LocalDateTime occurredAt
) implements Serializable {
}
