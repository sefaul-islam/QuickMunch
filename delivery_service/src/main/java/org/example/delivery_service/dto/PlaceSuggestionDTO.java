package org.example.delivery_service.dto;

import java.math.BigDecimal;

public record PlaceSuggestionDTO(
        String placeId,
        String provider,
        String displayName,
        String mainText,
        String secondaryText,
        String street,
        String city,
        String state,
        String postalCode,
        String country,
        BigDecimal latitude,
        BigDecimal longitude
) {
}
