package com.example.order_service.dto;

public record RestaurantDTO(
        Long id,
        String ownerId,
        String name,
        Boolean isActive,
        Boolean isOpen
) {
    public RestaurantDTO(Long id, String name, Boolean isActive, Boolean isOpen) {
        this(id, null, name, isActive, isOpen);
    }
}
