package com.example.restaurant_service.service;

import com.example.restaurant_service.dto.request.CreateRestaurantRequest;
import com.example.restaurant_service.dto.request.SubmitRestaurantApplicationRequest;
import com.example.restaurant_service.entity.Restaurant;
import com.example.restaurant_service.entity.RestaurantApplication;
import com.example.restaurant_service.enums.ApplicationStatus;
import com.example.restaurant_service.exception.ApplicationAlreadyApprovedException;
import com.example.restaurant_service.exception.ApplicationNotFoundException;
import com.example.restaurant_service.exception.DuplicateActiveApplicationException;
import com.example.restaurant_service.exception.InvalidApplicationStateException;
import com.example.restaurant_service.exception.MissingRejectionReasonException;
import com.example.restaurant_service.mapper.RestaurantApplicationMapper;
import com.example.restaurant_service.mapper.RestaurantMapper;
import com.example.restaurant_service.repository.RestaurantApplicationRepository;
import com.example.restaurant_service.repository.RestaurantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Handles transactional database state transitions for restaurant applications
 * and outbox event persistence without performing remote HTTP calls inside DB transactions.
 */
@Service
@RequiredArgsConstructor
public class RestaurantApplicationPersistenceService {

    private static final List<ApplicationStatus> ACTIVE_STATUSES =
            List.of(ApplicationStatus.PENDING, ApplicationStatus.UNDER_REVIEW);

    private final RestaurantApplicationRepository applicationRepository;
    private final RestaurantRepository restaurantRepository;
    private final OutboxEventService outboxEventService;

    @Transactional
    public RestaurantApplication submitApplication(
            SubmitRestaurantApplicationRequest request,
            String applicantId,
            String normalizedLogoKey
    ) {
        if (applicationRepository.existsByApplicantIdAndStatusIn(applicantId, ACTIVE_STATUSES)) {
            throw new DuplicateActiveApplicationException(applicantId);
        }

        RestaurantApplication application =
                RestaurantApplicationMapper.toEntity(request, applicantId, normalizedLogoKey);
        RestaurantApplication saved = applicationRepository.saveAndFlush(application);
        outboxEventService.enqueueApplicationSubmitted(saved);
        return saved;
    }

    @Transactional(readOnly = true)
    public RestaurantApplication getMyApplication(String applicantId) {
        return applicationRepository.findTopByApplicantIdOrderByCreatedAtDesc(applicantId)
                .orElseThrow(() -> new ApplicationNotFoundException(
                        "No restaurant application found for current user"));
    }

    @Transactional(readOnly = true)
    public Page<RestaurantApplication> getApplications(ApplicationStatus status, Pageable pageable) {
        if (status != null) {
            return applicationRepository.findAllByStatus(status, pageable);
        }
        return applicationRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public RestaurantApplication getApplicationById(Long id) {
        return applicationRepository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
    }

    @Transactional
    public RestaurantApplication moveToUnderReview(Long id, String adminId) {
        RestaurantApplication application = applicationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));

        if (application.getStatus() == ApplicationStatus.APPROVED) {
            throw new ApplicationAlreadyApprovedException(id);
        }
        if (application.getStatus() != ApplicationStatus.PENDING) {
            throw new InvalidApplicationStateException(
                    "Only PENDING applications can be moved to UNDER_REVIEW. Current status: "
                            + application.getStatus());
        }

        application.setStatus(ApplicationStatus.UNDER_REVIEW);
        application.setReviewedBy(adminId);
        application.setReviewedAt(LocalDateTime.now());
        return applicationRepository.saveAndFlush(application);
    }

    @Transactional
    @CacheEvict(value = "restaurants", key = "'all'")
    public RestaurantApplication approveAndCreateRestaurant(Long id, String adminId) {
        RestaurantApplication application = applicationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));

        if (application.getStatus() == ApplicationStatus.APPROVED || application.getRestaurantId() != null) {
            throw new ApplicationAlreadyApprovedException(id);
        }
        if (application.getStatus() == ApplicationStatus.REJECTED) {
            throw new InvalidApplicationStateException(
                    "Rejected applications cannot be approved; applicant must submit a new application");
        }

        CreateRestaurantRequest restaurantRequest = new CreateRestaurantRequest(
                application.getRestaurantName(),
                application.getDescription(),
                application.getContactNumber(),
                application.getAddress(),
                application.getLogoObjectKey(),
                application.getLatitude(),
                application.getLongitude()
        );

        Restaurant restaurant = RestaurantMapper.toEntity(restaurantRequest, application.getApplicantId());
        Restaurant savedRestaurant = restaurantRepository.saveAndFlush(restaurant);

        application.setStatus(ApplicationStatus.APPROVED);
        application.setRestaurantId(savedRestaurant.getId());
        application.setRejectionReason(null);
        application.setReviewedBy(adminId);
        application.setReviewedAt(LocalDateTime.now());
        application.setRoleAssigned(false);

        RestaurantApplication savedApplication = applicationRepository.saveAndFlush(application);
        outboxEventService.enqueueApplicationApproved(savedApplication);
        return savedApplication;
    }

    @Transactional
    public RestaurantApplication rejectApplication(Long id, String rejectionReason, String adminId) {
        if (rejectionReason == null || rejectionReason.isBlank()) {
            throw new MissingRejectionReasonException();
        }

        RestaurantApplication application = applicationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));

        if (application.getStatus() == ApplicationStatus.APPROVED) {
            throw new ApplicationAlreadyApprovedException(id);
        }
        if (application.getStatus() == ApplicationStatus.REJECTED) {
            throw new InvalidApplicationStateException("Application is already rejected");
        }

        application.setStatus(ApplicationStatus.REJECTED);
        application.setRejectionReason(rejectionReason.trim());
        application.setReviewedBy(adminId);
        application.setReviewedAt(LocalDateTime.now());

        RestaurantApplication savedApplication = applicationRepository.saveAndFlush(application);
        outboxEventService.enqueueApplicationRejected(savedApplication);
        return savedApplication;
    }

    @Transactional
    public RestaurantApplication markRoleAssigned(Long applicationId) {
        RestaurantApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ApplicationNotFoundException(applicationId));
        application.setRoleAssigned(true);
        application.setRoleAssignmentAttempts(application.getRoleAssignmentAttempts() + 1);
        application.setRoleAssignmentError(null);
        return applicationRepository.saveAndFlush(application);
    }

    @Transactional
    public void recordRoleAssignmentFailure(Long applicationId, String errorMessage) {
        applicationRepository.findById(applicationId).ifPresent(application -> {
            application.setRoleAssigned(false);
            application.setRoleAssignmentAttempts(application.getRoleAssignmentAttempts() + 1);
            application.setRoleAssignmentError(truncateError(errorMessage));
            applicationRepository.saveAndFlush(application);
        });
    }

    @Transactional(readOnly = true)
    public List<RestaurantApplication> findPendingRoleAssignments() {
        return applicationRepository.findTop50ByStatusAndRoleAssignedFalseOrderByReviewedAtAsc(
                ApplicationStatus.APPROVED);
    }

    private String truncateError(String error) {
        if (error == null) {
            return "Unknown role assignment error";
        }
        return error.length() <= 500 ? error : error.substring(0, 500);
    }
}
