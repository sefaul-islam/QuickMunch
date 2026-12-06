package com.example.notification_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderEvent(
        String orderNumber,
        String userId,
        Long restaurantId,
        String email,
        String status,
        BigDecimal totalAmount,
        DeliveryAddressDTO deliveryAddress,
        String eventType,
        LocalDateTime timestamp
) implements Serializable {}
