package com.example.order_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RestaurantDTO(
        Long id,
        String ownerId,
        String name,
        Boolean isActive,
        Boolean isOpen,
        String address,
        BigDecimal latitude,
        BigDecimal longitude
) {
    public RestaurantDTO(Long id, String name, Boolean isActive, Boolean isOpen) {
        this(id, null, name, isActive, isOpen, null, null, null);
    }

    public RestaurantDTO(Long id, String ownerId, String name, Boolean isActive, Boolean isOpen) {
        this(id, ownerId, name, isActive, isOpen, null, null, null);
    }
}
