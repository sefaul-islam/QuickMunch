package org.example.payment_service.exception;

public class InvalidCallbackTokenException extends RuntimeException {

    public InvalidCallbackTokenException(String message) {
        super(message);
    }
}
