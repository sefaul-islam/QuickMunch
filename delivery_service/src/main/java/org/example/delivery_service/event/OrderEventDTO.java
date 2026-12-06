package org.example.delivery_service.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderEventDTO(
        Long orderId,
        String orderNumber,
        String userId,
        Long restaurantId,
        String email,
        String status,
        BigDecimal totalAmount,
        OrderDeliveryAddressDTO deliveryAddress,
        String eventType,
        LocalDateTime timestamp,
        String pickupAddress,
        BigDecimal pickupLatitude,
        BigDecimal pickupLongitude
) {
    public OrderEventDTO(
            Long orderId,
            String orderNumber,
            String userId,
            Long restaurantId,
            String email,
            String status,
            BigDecimal totalAmount,
            OrderDeliveryAddressDTO deliveryAddress,
            String eventType,
            LocalDateTime timestamp
    ) {
        this(
                orderId,
                orderNumber,
                userId,
                restaurantId,
                email,
                status,
                totalAmount,
                deliveryAddress,
                eventType,
                timestamp,
                null,
                null,
                null
        );
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OrderDeliveryAddressDTO(
            String label,
            String street,
            String city,
            String state,
            String postalCode,
            String country,
            String recipientName,
            String recipientPhoneNumber,
            String deliveryInstructions,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
    }
}
