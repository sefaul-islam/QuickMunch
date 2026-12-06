package org.example.payment_service.dto;

import java.math.BigDecimal;

public record SslCommerzSessionRequest(
        String tranId,
        BigDecimal totalAmount,
        String currency,
        String successUrl,
        String failUrl,
        String cancelUrl,
        String ipnUrl,
        String productName,
        String customerName,
        String customerEmail,
        String customerPhone,
        String customerAddress,
        String customerCity,
        String customerCountry
) {
}
