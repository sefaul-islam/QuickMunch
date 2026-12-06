package org.example.payment_service.enums;

public enum PaymentStatus {
    INITIATED,
    PENDING,
    PAID,
    FAILED,
    CANCELLED,
    REFUNDED;

    public boolean isTerminal() {
        return this == PAID || this == FAILED || this == CANCELLED || this == REFUNDED;
    }

    public boolean isFinalSuccess() {
        return this == PAID || this == REFUNDED;
    }
}
