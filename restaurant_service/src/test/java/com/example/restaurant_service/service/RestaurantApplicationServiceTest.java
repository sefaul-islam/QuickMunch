package com.example.restaurant_service.service;

import com.example.restaurant_service.client.KeycloakAdminClient;
import com.example.restaurant_service.dto.request.SubmitRestaurantApplicationRequest;
import com.example.restaurant_service.dto.request.UpdateApplicationStatusRequest;
import com.example.restaurant_service.dto.response.PageResponse;
import com.example.restaurant_service.dto.response.RestaurantApplicationResponse;
import com.example.restaurant_service.entity.RestaurantApplication;
import com.example.restaurant_service.enums.ApplicationStatus;
import com.example.restaurant_service.exception.ApplicationAlreadyApprovedException;
import com.example.restaurant_service.exception.DuplicateActiveApplicationException;
import com.example.restaurant_service.exception.InvalidApplicationStateException;
import com.example.restaurant_service.exception.KeycloakRoleAssignmentException;
import com.example.restaurant_service.exception.MissingRejectionReasonException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RestaurantApplicationServiceTest {

    @Mock
    private RestaurantApplicationPersistenceService persistenceService;

    @Mock
    private S3Service s3Service;

    @Mock
    private KeycloakAdminClient keycloakAdminClient;

    @InjectMocks
    private RestaurantApplicationService applicationService;

    private SubmitRestaurantApplicationRequest validRequest() {
        return new SubmitRestaurantApplicationRequest(
                "Cedar Bistro",
                "Wood-fired kitchen",
                "88 Cedar St",
                "+1 555-2211",
                "cedar@example.com",
                "Mediterranean",
                "restaurant-applications/kc-1/logo.png"
        );
    }

    @Test
    void submitApplication_validatesLogoAndPersistsPending() {
        SubmitRestaurantApplicationRequest request = validRequest();
        when(s3Service.validateAndNormalizeApplicationLogoKey("kc-1", request.logoObjectKey()))
                .thenReturn("restaurant-applications/kc-1/logo.png");
        when(persistenceService.submitApplication(request, "kc-1", "restaurant-applications/kc-1/logo.png"))
                .thenReturn(RestaurantApplication.builder()
                        .id(1L)
                        .applicantId("kc-1")
                        .restaurantName("Cedar Bistro")
                        .status(ApplicationStatus.PENDING)
                        .logoObjectKey("restaurant-applications/kc-1/logo.png")
                        .build());

        RestaurantApplicationResponse response = applicationService.submitApplication(request, "kc-1");

        assertEquals(1L, response.id());
        assertEquals("kc-1", response.applicantId());
        assertEquals(ApplicationStatus.PENDING, response.status());
    }

    @Test
    void submitApplication_duplicateActive_throwsConflict() {
        SubmitRestaurantApplicationRequest request = validRequest();
        when(s3Service.validateAndNormalizeApplicationLogoKey(any(), any())).thenReturn(null);
        when(persistenceService.submitApplication(any(), eq("kc-1"), any()))
                .thenThrow(new DuplicateActiveApplicationException("kc-1"));

        assertThrows(DuplicateActiveApplicationException.class,
                () -> applicationService.submitApplication(request, "kc-1"));
    }

    @Test
    void getApplications_returnsPaginatedResults() {
        PageRequest pageable = PageRequest.of(0, 10);
        RestaurantApplication app = RestaurantApplication.builder()
                .id(1L).applicantId("kc-1").restaurantName("Cedar").status(ApplicationStatus.PENDING).build();
        when(persistenceService.getApplications(ApplicationStatus.PENDING, pageable))
                .thenReturn(new PageImpl<>(List.of(app), pageable, 1));

        PageResponse<RestaurantApplicationResponse> page =
                applicationService.getApplications(ApplicationStatus.PENDING, pageable);

        assertEquals(1, page.totalElements());
        assertEquals("Cedar", page.content().get(0).restaurantName());
    }

    @Test
    void updateStatus_approve_assignsKeycloakRoleAndMarksSynced() {
        RestaurantApplication approved = RestaurantApplication.builder()
                .id(10L)
                .applicantId("kc-1")
                .restaurantId(55L)
                .status(ApplicationStatus.APPROVED)
                .reviewedBy("admin-1")
                .reviewedAt(LocalDateTime.now())
                .roleAssigned(false)
                .build();
        RestaurantApplication synced = RestaurantApplication.builder()
                .id(10L)
                .applicantId("kc-1")
                .restaurantId(55L)
                .status(ApplicationStatus.APPROVED)
                .reviewedBy("admin-1")
                .reviewedAt(approved.getReviewedAt())
                .roleAssigned(true)
                .build();

        when(persistenceService.approveAndCreateRestaurant(10L, "admin-1")).thenReturn(approved);
        doNothing().when(keycloakAdminClient).assignRestaurantOwnerRole("kc-1");
        when(persistenceService.markRoleAssigned(10L)).thenReturn(synced);

        RestaurantApplicationResponse response = applicationService.updateStatus(
                10L, new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null), "admin-1");

        assertEquals(ApplicationStatus.APPROVED, response.status());
        assertEquals(55L, response.restaurantId());
        assertTrue(response.roleAssigned());
        verify(keycloakAdminClient).assignRestaurantOwnerRole("kc-1");
    }

    @Test
    void updateStatus_approve_whenKeycloakFails_recordsFailureAndThrows() {
        RestaurantApplication approved = RestaurantApplication.builder()
                .id(10L)
                .applicantId("kc-1")
                .restaurantId(55L)
                .status(ApplicationStatus.APPROVED)
                .roleAssigned(false)
                .build();

        when(persistenceService.approveAndCreateRestaurant(10L, "admin-1")).thenReturn(approved);
        doThrow(new KeycloakRoleAssignmentException("Keycloak down"))
                .when(keycloakAdminClient).assignRestaurantOwnerRole("kc-1");

        assertThrows(KeycloakRoleAssignmentException.class, () ->
                applicationService.updateStatus(
                        10L, new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null), "admin-1"));

        verify(persistenceService).recordRoleAssignmentFailure(eq(10L), contains("Keycloak down"));
    }

    @Test
    void reconcilePendingRoleAssignments_retriesAndMarksAssignedOnSuccess() {
        RestaurantApplication pendingSync = RestaurantApplication.builder()
                .id(10L)
                .applicantId("kc-1")
                .restaurantId(55L)
                .status(ApplicationStatus.APPROVED)
                .roleAssigned(false)
                .build();

        when(persistenceService.findPendingRoleAssignments()).thenReturn(List.of(pendingSync));
        doNothing().when(keycloakAdminClient).assignRestaurantOwnerRole("kc-1");
        when(persistenceService.markRoleAssigned(10L)).thenReturn(pendingSync);

        applicationService.reconcilePendingRoleAssignments();

        verify(keycloakAdminClient).assignRestaurantOwnerRole("kc-1");
        verify(persistenceService).markRoleAssigned(10L);
    }

    @Test
    void updateStatus_reject_withoutReason_throwsMissingRejectionReason() {
        assertThrows(MissingRejectionReasonException.class, () ->
                applicationService.updateStatus(
                        10L, new UpdateApplicationStatusRequest(ApplicationStatus.REJECTED, "  "), "admin-1"));
        verifyNoInteractions(persistenceService);
    }

    @Test
    void updateStatus_nonTerminalStatus_throwsIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () ->
                applicationService.updateStatus(
                        10L, new UpdateApplicationStatusRequest(ApplicationStatus.PENDING, null), "admin-1"));
    }

    @Test
    void updateStatus_alreadyApproved_propagatesConflict() {
        when(persistenceService.approveAndCreateRestaurant(10L, "admin-1"))
                .thenThrow(new ApplicationAlreadyApprovedException(10L));

        assertThrows(ApplicationAlreadyApprovedException.class, () ->
                applicationService.updateStatus(
                        10L, new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null), "admin-1"));
        verifyNoInteractions(keycloakAdminClient);
    }

    @Test
    void moveToUnderReview_invalidState_propagatesConflict() {
        when(persistenceService.moveToUnderReview(10L, "admin-1"))
                .thenThrow(new InvalidApplicationStateException("Cannot review rejected application"));

        assertThrows(InvalidApplicationStateException.class,
                () -> applicationService.moveToUnderReview(10L, "admin-1"));
    }
}
