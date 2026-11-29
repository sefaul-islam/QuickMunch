package com.example.restaurant_service.exception;

public class ApplicationNotFoundException extends RuntimeException {
    public ApplicationNotFoundException(Long id) {
        super("Restaurant application not found with id: " + id);
    }

    public ApplicationNotFoundException(String message) {
        super(message);
    }
}
