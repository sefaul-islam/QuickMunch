package com.example.restaurant_service.mapper;

import com.example.restaurant_service.dto.request.SubmitRestaurantApplicationRequest;
import com.example.restaurant_service.dto.response.RestaurantApplicationResponse;
import com.example.restaurant_service.entity.RestaurantApplication;
import com.example.restaurant_service.enums.ApplicationStatus;

public final class RestaurantApplicationMapper {

    private RestaurantApplicationMapper() {
    }

    public static RestaurantApplication toEntity(
            SubmitRestaurantApplicationRequest request,
            String applicantId,
            String normalizedLogoKey
    ) {
        return RestaurantApplication.builder()
                .applicantId(applicantId)
                .restaurantName(request.restaurantName().trim())
                .description(request.description() != null ? request.description().trim() : null)
                .address(request.address().trim())
                .latitude(request.latitude())
                .longitude(request.longitude())
                .contactNumber(request.contactNumber().trim())
                .email(request.email().trim())
                .cuisineType(request.cuisineType().trim())
                .logoObjectKey(normalizedLogoKey)
                .status(ApplicationStatus.PENDING)
                .roleAssigned(false)
                .roleAssignmentAttempts(0)
                .build();
    }

    public static RestaurantApplicationResponse toResponse(RestaurantApplication application) {
        return new RestaurantApplicationResponse(
                application.getId(),
                application.getApplicantId(),
                application.getRestaurantName(),
                application.getDescription(),
                application.getAddress(),
                application.getContactNumber(),
                application.getEmail(),
                application.getCuisineType(),
                application.getLogoObjectKey(),
                application.getStatus(),
                application.getRejectionReason(),
                application.getRestaurantId(),
                application.getReviewedBy(),
                application.getReviewedAt(),
                application.getRoleAssigned(),
                application.getCreatedAt(),
                application.getUpdatedAt(),
                application.getLatitude(),
                application.getLongitude()
        );
    }
}
