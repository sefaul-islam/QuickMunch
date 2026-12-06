package org.example.delivery_service.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.delivery_service.dto.*;
import org.example.delivery_service.service.DeliveryService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/deliveries")
@RequiredArgsConstructor
public class DeliveryController {

    private final DeliveryService deliveryService;

    @PostMapping
    @PreAuthorize("hasAnyRole('RESTAURANT_OWNER', 'ADMIN')")
    public ResponseEntity<DeliveryResponse> createDelivery(@Valid @RequestBody CreateDeliveryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(deliveryService.createDelivery(request));
    }

    @GetMapping("/available")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<List<DeliveryResponse>> getAvailableDeliveries(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(deliveryService.getAvailableDeliveries(jwt.getSubject()));
    }

    @GetMapping("/rider/me")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<List<DeliveryResponse>> getMyRiderDeliveries(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(deliveryService.getRiderDeliveries(jwt.getSubject()));
    }

    @PostMapping("/{deliveryId}/accept")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<DeliveryResponse> acceptDelivery(
            @PathVariable Long deliveryId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(deliveryService.acceptDelivery(deliveryId, jwt.getSubject()));
    }

    @PostMapping("/{deliveryId}/auto-assign")
    @PreAuthorize("hasAnyRole('RESTAURANT_OWNER', 'ADMIN')")
    public ResponseEntity<DeliveryResponse> autoAssignNearestRider(
            @PathVariable Long deliveryId,
            @RequestParam(value = "radiusKm", defaultValue = "10.0") double radiusKm
    ) {
        return ResponseEntity.ok(deliveryService.autoAssignNearestRider(deliveryId, radiusKm));
    }

    @PatchMapping("/{deliveryId}/status")
    @PreAuthorize("hasAnyRole('DELIVERY_MAN', 'ADMIN')")
    public ResponseEntity<DeliveryResponse> updateDeliveryStatus(
            @PathVariable Long deliveryId,
            @Valid @RequestBody UpdateDeliveryStatusRequest request,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return ResponseEntity.ok(deliveryService.updateDeliveryStatus(
                deliveryId, request, jwt.getSubject(), hasRole(authentication, "ROLE_ADMIN")
        ));
    }

    @GetMapping("/order/{orderId}")
    public ResponseEntity<DeliveryResponse> getDeliveryByOrderId(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return ResponseEntity.ok(deliveryService.getDeliveryByOrderId(
                orderId, jwt.getSubject(), isPrivilegedTracker(authentication)
        ));
    }

    @GetMapping("/order/{orderId}/tracking")
    public ResponseEntity<DeliveryTrackingResponse> getTrackingByOrderId(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return ResponseEntity.ok(deliveryService.getTrackingByOrderId(
                orderId, jwt.getSubject(), isPrivilegedTracker(authentication)
        ));
    }

    @GetMapping("/{deliveryId}/tracking")
    public ResponseEntity<DeliveryTrackingResponse> getTrackingByDeliveryId(
            @PathVariable Long deliveryId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return ResponseEntity.ok(deliveryService.getTrackingByDeliveryId(
                deliveryId, jwt.getSubject(), isPrivilegedTracker(authentication)
        ));
    }

    @GetMapping(value = "/{deliveryId}/track/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamTrackingByDeliveryId(
            @PathVariable Long deliveryId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return deliveryService.streamTrackingByDeliveryId(
                deliveryId, jwt.getSubject(), isPrivilegedTracker(authentication)
        );
    }

    @GetMapping(value = "/order/{orderId}/track/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamTrackingByOrderId(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return deliveryService.streamTrackingByOrderId(
                orderId, jwt.getSubject(), isPrivilegedTracker(authentication)
        );
    }

    private boolean isPrivilegedTracker(Authentication authentication) {
        return hasRole(authentication, "ROLE_ADMIN") || hasRole(authentication, "ROLE_RESTAURANT_OWNER");
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }
}
