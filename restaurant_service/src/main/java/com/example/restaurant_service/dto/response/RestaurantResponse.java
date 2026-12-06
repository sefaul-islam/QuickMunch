package com.example.restaurant_service.dto.response;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RestaurantResponse(
        Long id,
        String ownerId,
        String name,
        String description,
        String phoneNumber,
        String address,
        String imageUrl,
        Boolean isActive,
        Boolean isOpen,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        BigDecimal latitude,
        BigDecimal longitude
) implements Serializable {
    public RestaurantResponse(
            Long id,
            String ownerId,
            String name,
            String description,
            String phoneNumber,
            String address,
            String imageUrl,
            Boolean isActive,
            Boolean isOpen,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(id, ownerId, name, description, phoneNumber, address, imageUrl, isActive, isOpen, createdAt, updatedAt, null, null);
    }
}
