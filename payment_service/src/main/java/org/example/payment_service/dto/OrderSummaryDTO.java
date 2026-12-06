package org.example.payment_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderSummaryDTO(
        Long id,
        String orderNumber,
        String userId,
        Long restaurantId,
        String status,
        String paymentStatus,
        BigDecimal totalAmount
) {
}
