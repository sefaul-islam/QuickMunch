package org.example.payment_service.exception;

public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(String identifier) {
        super("Payment transaction not found: " + identifier);
    }
}
