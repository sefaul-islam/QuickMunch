package com.example.restaurant_service.dto.response;

import com.example.restaurant_service.enums.ApplicationStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RestaurantApplicationResponse(
        Long id,
        String applicantId,
        String restaurantName,
        String description,
        String address,
        String contactNumber,
        String email,
        String cuisineType,
        String logoObjectKey,
        ApplicationStatus status,
        String rejectionReason,
        Long restaurantId,
        String reviewedBy,
        LocalDateTime reviewedAt,
        Boolean roleAssigned,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        BigDecimal latitude,
        BigDecimal longitude
) {
    public RestaurantApplicationResponse(
            Long id,
            String applicantId,
            String restaurantName,
            String description,
            String address,
            String contactNumber,
            String email,
            String cuisineType,
            String logoObjectKey,
            ApplicationStatus status,
            String rejectionReason,
            Long restaurantId,
            String reviewedBy,
            LocalDateTime reviewedAt,
            Boolean roleAssigned,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(
                id,
                applicantId,
                restaurantName,
                description,
                address,
                contactNumber,
                email,
                cuisineType,
                logoObjectKey,
                status,
                rejectionReason,
                restaurantId,
                reviewedBy,
                reviewedAt,
                roleAssigned,
                createdAt,
                updatedAt,
                null,
                null
        );
    }
}
