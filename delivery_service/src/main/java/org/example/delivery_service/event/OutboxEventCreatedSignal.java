package org.example.delivery_service.event;

import java.util.UUID;

public record OutboxEventCreatedSignal(UUID outboxEventId) {
}
