package com.example.restaurant_service.controller;

import com.example.restaurant_service.dto.request.SubmitRestaurantApplicationRequest;
import com.example.restaurant_service.dto.request.UploadUrlRequest;
import com.example.restaurant_service.dto.response.RestaurantApplicationResponse;
import com.example.restaurant_service.dto.response.UploadUrlResponse;
import com.example.restaurant_service.security.KeycloakSecurityUtil;
import com.example.restaurant_service.service.RestaurantApplicationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/restaurant-applications")
@RequiredArgsConstructor
public class RestaurantApplicationController {

    private final RestaurantApplicationService applicationService;

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<RestaurantApplicationResponse> submitApplication(
            @Valid @RequestBody SubmitRestaurantApplicationRequest request,
            Authentication authentication
    ) {
        String applicantId = KeycloakSecurityUtil.getKeycloakId(authentication);
        RestaurantApplicationResponse response =
                applicationService.submitApplication(request, applicantId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'RESTAURANT_OWNER', 'ADMIN')")
    public ResponseEntity<RestaurantApplicationResponse> getMyApplication(
            Authentication authentication
    ) {
        String applicantId = KeycloakSecurityUtil.getKeycloakId(authentication);
        return ResponseEntity.ok(applicationService.getMyApplication(applicantId));
    }

    @PostMapping("/logo/upload-url")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<UploadUrlResponse> generateLogoUploadUrl(
            @Valid @RequestBody UploadUrlRequest request,
            Authentication authentication
    ) {
        String applicantId = KeycloakSecurityUtil.getKeycloakId(authentication);
        return ResponseEntity.ok(applicationService.generateLogoUploadUrl(request, applicantId));
    }
}
