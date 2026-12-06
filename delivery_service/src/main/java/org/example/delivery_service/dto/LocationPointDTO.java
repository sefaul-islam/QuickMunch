package org.example.delivery_service.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record LocationPointDTO(
        BigDecimal latitude,
        BigDecimal longitude,
        Double heading,
        Double speedKmh,
        Double accuracyMeters,
        LocalDateTime recordedAt
) {
}
