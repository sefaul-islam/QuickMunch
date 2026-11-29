package com.example.restaurant_service.exception;

public class KeycloakRoleAssignmentException extends RuntimeException {
    public KeycloakRoleAssignmentException(String message, Throwable cause) {
        super(message, cause);
    }

    public KeycloakRoleAssignmentException(String message) {
        super(message);
    }
}
