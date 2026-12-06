package org.example.payment_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SslCommerzSessionResponse(
        String status,
        @JsonProperty("failedreason") String failedReason,
        @JsonProperty("sessionkey") String sessionKey,
        @JsonProperty("GatewayPageURL") String gatewayPageUrl
) {
}
