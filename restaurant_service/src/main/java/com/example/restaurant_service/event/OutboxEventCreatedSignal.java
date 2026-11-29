package com.example.restaurant_service.event;

import java.util.UUID;

public record OutboxEventCreatedSignal(UUID outboxEventId) {
}
