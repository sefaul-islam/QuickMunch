package com.example.restaurant_service.exception;

public class MissingRejectionReasonException extends RuntimeException {
    public MissingRejectionReasonException() {
        super("Rejection reason is required when rejecting an application");
    }
}
