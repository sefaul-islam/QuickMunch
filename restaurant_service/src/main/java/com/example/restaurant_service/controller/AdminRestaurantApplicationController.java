package com.example.restaurant_service.controller;

import com.example.restaurant_service.dto.request.UpdateApplicationStatusRequest;
import com.example.restaurant_service.dto.response.PageResponse;
import com.example.restaurant_service.dto.response.RestaurantApplicationResponse;
import com.example.restaurant_service.enums.ApplicationStatus;
import com.example.restaurant_service.security.KeycloakSecurityUtil;
import com.example.restaurant_service.service.RestaurantApplicationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/restaurant-applications")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminRestaurantApplicationController {

    private final RestaurantApplicationService applicationService;

    @GetMapping
    public ResponseEntity<PageResponse<RestaurantApplicationResponse>> getApplications(
            @RequestParam(required = false) ApplicationStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(applicationService.getApplications(status, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<RestaurantApplicationResponse> getApplication(@PathVariable Long id) {
        return ResponseEntity.ok(applicationService.getApplication(id));
    }

    @PatchMapping("/{id}/review")
    public ResponseEntity<RestaurantApplicationResponse> moveToUnderReview(
            @PathVariable Long id,
            Authentication authentication
    ) {
        String adminId = KeycloakSecurityUtil.getKeycloakId(authentication);
        return ResponseEntity.ok(applicationService.moveToUnderReview(id, adminId));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<RestaurantApplicationResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateApplicationStatusRequest request,
            Authentication authentication
    ) {
        String adminId = KeycloakSecurityUtil.getKeycloakId(authentication);
        return ResponseEntity.ok(applicationService.updateStatus(id, request, adminId));
    }

    @PostMapping("/{id}/reconcile-role")
    public ResponseEntity<RestaurantApplicationResponse> reconcileRoleAssignment(
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(applicationService.reconcileRoleAssignment(id));
    }
    // End of AdminRestaurantApplicationController
}
