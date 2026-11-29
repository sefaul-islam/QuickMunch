package com.example.restaurant_service.exception;

public class ApplicationAlreadyApprovedException extends RuntimeException {
    public ApplicationAlreadyApprovedException(Long id) {
        super("Restaurant application is already approved with id: " + id);
    }
}
