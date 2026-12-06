package com.example.order_service.dto;

import com.example.order_service.enums.OrderStatus;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderEvent(
        Long orderId,
        String orderNumber,
        String userId,
        Long restaurantId,
        String email,
        OrderStatus status,
        BigDecimal totalAmount,
        DeliveryAddressDTO deliveryAddress,
        String eventType,
        LocalDateTime timestamp,
        String pickupAddress,
        BigDecimal pickupLatitude,
        BigDecimal pickupLongitude
) implements Serializable {

    public OrderEvent(
            Long orderId,
            String orderNumber,
            String userId,
            Long restaurantId,
            String email,
            OrderStatus status,
            BigDecimal totalAmount,
            DeliveryAddressDTO deliveryAddress,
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

    public OrderEvent(
            String orderNumber,
            String userId,
            Long restaurantId,
            String email,
            OrderStatus status,
            BigDecimal totalAmount,
            DeliveryAddressDTO deliveryAddress,
            String eventType,
            LocalDateTime timestamp
    ) {
        this(
                null,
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
}
