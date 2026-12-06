package org.example.delivery_service.enums;

public enum DeliveryStatus {
    PENDING_ASSIGNMENT,
    ASSIGNED,
    ARRIVED_AT_RESTAURANT,
    PICKED_UP,
    IN_TRANSIT,
    DELIVERED,
    CANCELLED;

    public boolean isTerminal() {
        return this == DELIVERED || this == CANCELLED;
    }

    public boolean isActiveForRider() {
        return this == ASSIGNED
                || this == ARRIVED_AT_RESTAURANT
                || this == PICKED_UP
                || this == IN_TRANSIT;
    }
}
