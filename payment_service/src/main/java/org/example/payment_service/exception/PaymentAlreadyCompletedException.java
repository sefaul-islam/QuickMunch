package org.example.payment_service.exception;

public class PaymentAlreadyCompletedException extends RuntimeException {

    public PaymentAlreadyCompletedException(Long orderId) {
        super("Payment is already completed for order: " + orderId);
    }
}
