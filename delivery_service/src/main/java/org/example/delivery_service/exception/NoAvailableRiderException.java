package org.example.delivery_service.exception;

public class NoAvailableRiderException extends RuntimeException {
    public NoAvailableRiderException(String message) {
        super(message);
    }
}
