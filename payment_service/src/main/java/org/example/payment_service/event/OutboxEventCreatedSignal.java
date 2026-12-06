package org.example.payment_service.event;

import java.util.UUID;

public record OutboxEventCreatedSignal(UUID outboxEventId) {
}
