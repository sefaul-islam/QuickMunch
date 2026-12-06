package org.example.payment_service.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "payment.frontend")
public record PaymentRedirectProperties(
        @NotBlank String successUrl,
        @NotBlank String failUrl,
        @NotBlank String cancelUrl
) {
}
