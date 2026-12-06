package org.example.delivery_service.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.delivery_service.dto.*;
import org.example.delivery_service.service.RiderService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/deliveries/riders")
@RequiredArgsConstructor
public class RiderController {

    private final RiderService riderService;

    @PostMapping("/me")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<RiderResponse> upsertMyProfile(
            @Valid @RequestBody UpsertRiderProfileRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(riderService.upsertRiderProfile(jwt.getSubject(), request));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<RiderResponse> getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(riderService.getMyProfile(jwt.getSubject()));
    }

    @PatchMapping("/me/status")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<RiderResponse> updateMyShiftStatus(
            @Valid @RequestBody UpdateRiderStatusRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(riderService.updateShiftStatus(jwt.getSubject(), request.status()));
    }

    @PostMapping("/me/location")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<RiderResponse> updateMyLocation(
            @Valid @RequestBody UpdateRiderLocationRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(riderService.updateLocation(jwt.getSubject(), request));
    }

    @GetMapping("/nearby")
    @PreAuthorize("hasAnyRole('RESTAURANT_OWNER', 'ADMIN')")
    public ResponseEntity<List<NearbyRiderResponse>> findNearbyRiders(
            @RequestParam("lat") double latitude,
            @RequestParam("lng") double longitude,
            @RequestParam(value = "radiusKm", defaultValue = "5.0") double radiusKm,
            @RequestParam(value = "limit", defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok(riderService.findNearbyAvailableRiders(latitude, longitude, radiusKm, limit));
    }
}
