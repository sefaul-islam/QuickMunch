package com.example.order_service.controller;

import com.example.order_service.dto.CreateOrderDTO;
import com.example.order_service.dto.OrderConfirmationResponse;
import com.example.order_service.dto.OrderStatusUpdateDTO;
import com.example.order_service.enums.OrderStatus;
import com.example.order_service.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    public ResponseEntity<OrderConfirmationResponse> createOrder(
            @Valid @RequestBody CreateOrderDTO dto,
            @AuthenticationPrincipal Jwt jwt) {
        String keycloakId = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderService.createOrder(keycloakId, email, dto));
    }

    @GetMapping("/internal/{orderId}")
    @PreAuthorize("hasAnyRole('PAYMENT_SERVICE', 'ADMIN')")
    public ResponseEntity<OrderConfirmationResponse> getOrderInternal(@PathVariable Long orderId) {
        return ResponseEntity.ok(orderService.getOrderInternal(orderId));
    }

    @GetMapping("/number/{orderNumber}")
    public ResponseEntity<OrderConfirmationResponse> getOrderByNumber(
            @PathVariable String orderNumber,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        boolean isAdmin = hasAdminAuthority(authentication);
        return ResponseEntity.ok(orderService.getOrderByNumber(orderNumber, jwt.getSubject(), isAdmin));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderConfirmationResponse> getOrder(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt) {
        String keycloakId = jwt.getSubject();
        return ResponseEntity.ok(orderService.getOrder(orderId, keycloakId));
    }

    @GetMapping({ "", "/my" })
    public ResponseEntity<List<OrderConfirmationResponse>> getOrdersByUser(
            @RequestParam(value = "status", required = false) OrderStatus status,
            @AuthenticationPrincipal Jwt jwt) {
        if (status != null) {
            return ResponseEntity.ok(orderService.getOrdersByUserAndStatus(jwt.getSubject(), status));
        }
        return ResponseEntity.ok(orderService.getOrdersByUser(jwt.getSubject()));
    }

    @GetMapping("/restaurant/{restaurantId}")
    public ResponseEntity<List<OrderConfirmationResponse>> getOrdersByRestaurant(
            @PathVariable Long restaurantId,
            @RequestParam(value = "status", required = false) OrderStatus status,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        boolean isAdmin = hasAdminAuthority(authentication);
        if (status != null) {
            return ResponseEntity.ok(
                    orderService.getOrdersByRestaurantAndStatus(restaurantId, status, jwt.getSubject(), isAdmin)
            );
        }
        return ResponseEntity.ok(orderService.getOrdersByRestaurant(restaurantId, jwt.getSubject(), isAdmin));
    }

    @PatchMapping("/{orderId}/status")
    public ResponseEntity<OrderConfirmationResponse> updateOrderStatus(
            @PathVariable Long orderId,
            @Valid @RequestBody OrderStatusUpdateDTO dto,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        boolean isAdmin = hasAdminAuthority(authentication);
        return ResponseEntity.ok(orderService.updateOrderStatus(orderId, dto, jwt.getSubject(), isAdmin));
    }

    @PatchMapping("/{orderId}/cancel")
    public ResponseEntity<OrderConfirmationResponse> cancelOrder(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(
                orderService.cancelOrder(orderId, jwt.getClaimAsString("email"), jwt.getSubject())
        );
    }

    @PatchMapping("/{orderId}/confirm")
    public ResponseEntity<OrderConfirmationResponse> confirmOrder(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        return updateOrderStatus(orderId, new OrderStatusUpdateDTO(OrderStatus.CONFIRMED), jwt, authentication);
    }

    @PatchMapping("/{orderId}/prepare")
    public ResponseEntity<OrderConfirmationResponse> prepareOrder(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        return updateOrderStatus(orderId, new OrderStatusUpdateDTO(OrderStatus.PREPARING), jwt, authentication);
    }

    @PatchMapping("/{orderId}/ready")
    public ResponseEntity<OrderConfirmationResponse> markOrderReady(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        return updateOrderStatus(orderId, new OrderStatusUpdateDTO(OrderStatus.READY), jwt, authentication);
    }

    @PatchMapping("/{orderId}/out-for-delivery")
    public ResponseEntity<OrderConfirmationResponse> markOrderOutForDelivery(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        return updateOrderStatus(orderId, new OrderStatusUpdateDTO(OrderStatus.OUT_FOR_DELIVERY), jwt, authentication);
    }

    @PatchMapping("/{orderId}/deliver")
    public ResponseEntity<OrderConfirmationResponse> markOrderDelivered(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication) {
        return updateOrderStatus(orderId, new OrderStatusUpdateDTO(OrderStatus.DELIVERED), jwt, authentication);
    }

    private boolean hasAdminAuthority(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
