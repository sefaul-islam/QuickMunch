package com.example.user_service.dto;

import java.math.BigDecimal;

public record AddressResponseDTO(
        Long id,
        String label,
        String street,
        String city,
        String state,
        String zipCode,
        String country,
        BigDecimal latitude,
        BigDecimal longitude
) {
    public AddressResponseDTO(
            Long id,
            String label,
            String street,
            String city,
            String state,
            String zipCode,
            String country
    ) {
        this(id, label, street, city, state, zipCode, country, null, null);
    }
}
