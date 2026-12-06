package com.example.order_service.dto;

import java.util.UUID;

public record OutboxEventCreatedSignal(UUID outboxEventId) {
}
