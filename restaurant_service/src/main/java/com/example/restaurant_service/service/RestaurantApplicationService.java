package com.example.restaurant_service.service;

import com.example.restaurant_service.client.KeycloakAdminClient;
import com.example.restaurant_service.dto.request.SubmitRestaurantApplicationRequest;
import com.example.restaurant_service.dto.request.UpdateApplicationStatusRequest;
import com.example.restaurant_service.dto.request.UploadUrlRequest;
import com.example.restaurant_service.dto.response.PageResponse;
import com.example.restaurant_service.dto.response.RestaurantApplicationResponse;
import com.example.restaurant_service.dto.response.UploadUrlResponse;
import com.example.restaurant_service.entity.RestaurantApplication;
import com.example.restaurant_service.enums.ApplicationStatus;
import com.example.restaurant_service.exception.InvalidApplicationStateException;
import com.example.restaurant_service.exception.KeycloakRoleAssignmentException;
import com.example.restaurant_service.exception.MissingRejectionReasonException;
import com.example.restaurant_service.mapper.RestaurantApplicationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class RestaurantApplicationService {

    private final RestaurantApplicationPersistenceService persistenceService;
    private final S3Service s3Service;
    private final KeycloakAdminClient keycloakAdminClient;

    public UploadUrlResponse generateLogoUploadUrl(UploadUrlRequest request, String applicantId) {
        return s3Service.generateApplicationLogoUploadUrl(applicantId, request.contentType());
    }

    public RestaurantApplicationResponse submitApplication(
            SubmitRestaurantApplicationRequest request,
            String applicantId
    ) {
        String normalizedLogoKey = s3Service.validateAndNormalizeApplicationLogoKey(
                applicantId, request.logoObjectKey());
        RestaurantApplication saved =
                persistenceService.submitApplication(request, applicantId, normalizedLogoKey);
        return RestaurantApplicationMapper.toResponse(saved);
    }

    public RestaurantApplicationResponse getMyApplication(String applicantId) {
        return RestaurantApplicationMapper.toResponse(persistenceService.getMyApplication(applicantId));
    }

    public PageResponse<RestaurantApplicationResponse> getApplications(
            ApplicationStatus status,
            Pageable pageable
    ) {
        Page<RestaurantApplicationResponse> page = persistenceService.getApplications(status, pageable)
                .map(RestaurantApplicationMapper::toResponse);
        return PageResponse.from(page);
    }

    public RestaurantApplicationResponse getApplication(Long id) {
        return RestaurantApplicationMapper.toResponse(persistenceService.getApplicationById(id));
    }

    public RestaurantApplicationResponse moveToUnderReview(Long id, String adminId) {
        RestaurantApplication updated = persistenceService.moveToUnderReview(id, adminId);
        return RestaurantApplicationMapper.toResponse(updated);
    }

    public RestaurantApplicationResponse updateStatus(
            Long id,
            UpdateApplicationStatusRequest request,
            String adminId
    ) {
        if (request.status() == ApplicationStatus.REJECTED) {
            if (request.rejectionReason() == null || request.rejectionReason().isBlank()) {
                throw new MissingRejectionReasonException();
            }
            RestaurantApplication rejected =
                    persistenceService.rejectApplication(id, request.rejectionReason(), adminId);
            return RestaurantApplicationMapper.toResponse(rejected);
        }

        if (request.status() == ApplicationStatus.APPROVED) {
            RestaurantApplication approved = persistenceService.approveAndCreateRestaurant(id, adminId);
            RestaurantApplication synced = assignOwnerRoleWithReconciliation(approved, true);
            return RestaurantApplicationMapper.toResponse(synced);
        }

        throw new IllegalArgumentException("Target status must be APPROVED or REJECTED");
    }

    public RestaurantApplicationResponse reconcileRoleAssignment(Long applicationId) {
        RestaurantApplication application = persistenceService.getApplicationById(applicationId);
        if (application.getStatus() != ApplicationStatus.APPROVED) {
            throw new InvalidApplicationStateException(
                    "Only APPROVED applications can reconcile restaurant owner role assignment");
        }
        if (Boolean.TRUE.equals(application.getRoleAssigned())) {
            return RestaurantApplicationMapper.toResponse(application);
        }
        RestaurantApplication synced = assignOwnerRoleWithReconciliation(application, true);
        return RestaurantApplicationMapper.toResponse(synced);
    }

    @Scheduled(fixedDelayString = "${outbox.relay-interval-ms:30000}")
    public void reconcilePendingRoleAssignments() {
        List<RestaurantApplication> pending = persistenceService.findPendingRoleAssignments();
        for (RestaurantApplication application : pending) {
            assignOwnerRoleWithReconciliation(application, false);
        }
    }

    private RestaurantApplication assignOwnerRoleWithReconciliation(
            RestaurantApplication application,
            boolean throwOnFailure
    ) {
        try {
            keycloakAdminClient.assignRestaurantOwnerRole(application.getApplicantId());
            return persistenceService.markRoleAssigned(application.getId());
        } catch (KeycloakRoleAssignmentException ex) {
            persistenceService.recordRoleAssignmentFailure(application.getId(), ex.getMessage());
            log.error("Keycloak role assignment failed for approved application {} (applicant {}): {}",
                    application.getId(), application.getApplicantId(), ex.getMessage());
            if (throwOnFailure) {
                throw new KeycloakRoleAssignmentException(
                        "Application approved and restaurant created (id: " + application.getRestaurantId()
                                + "), but Keycloak role assignment failed and is queued for reconciliation",
                        ex
                );
            }
            return application;
        }
    }
}
