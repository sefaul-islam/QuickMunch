package org.example.payment_service.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "sslcommerz")
public record SslCommerzProperties(
        @NotBlank String storeId,
        @NotBlank String storePassword,
        boolean sandbox,
        String baseUrl,
        @NotBlank String callbackBaseUrl,
        @NotBlank String currency,
        @Positive int connectTimeoutMs,
        @Positive int readTimeoutMs
) {
    private static final String SANDBOX_BASE_URL = "https://sandbox.sslcommerz.com";
    private static final String LIVE_BASE_URL = "https://securepay.sslcommerz.com";

    public String resolveBaseUrl() {
        String resolved = (baseUrl != null && !baseUrl.isBlank())
                ? baseUrl.trim()
                : (sandbox ? SANDBOX_BASE_URL : LIVE_BASE_URL);
        return resolved.endsWith("/") ? resolved.substring(0, resolved.length() - 1) : resolved;
    }

    public String resolveCallbackBaseUrl() {
        String trimmed = callbackBaseUrl.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
