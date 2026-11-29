package com.example.restaurant_service.exception;

public class DuplicateActiveApplicationException extends RuntimeException {
    public DuplicateActiveApplicationException(String applicantId) {
        super("An active restaurant application already exists for applicant: " + applicantId);
    }
}
