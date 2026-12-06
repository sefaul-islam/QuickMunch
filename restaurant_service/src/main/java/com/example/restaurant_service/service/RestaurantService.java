package com.example.restaurant_service.service;

import com.example.restaurant_service.dto.request.CreateRestaurantRequest;
import com.example.restaurant_service.dto.request.UpdateRestaurantRequest;
import com.example.restaurant_service.dto.request.UploadUrlRequest;
import com.example.restaurant_service.dto.response.RestaurantResponse;
import com.example.restaurant_service.dto.response.UploadUrlResponse;
import com.example.restaurant_service.entity.Restaurant;
import com.example.restaurant_service.exception.RestaurantHasDependentsException;
import com.example.restaurant_service.exception.RestaurantNotFoundException;
import com.example.restaurant_service.exception.RestaurantOwnershipException;
import com.example.restaurant_service.mapper.RestaurantMapper;
import com.example.restaurant_service.repository.CategoryRepository;
import com.example.restaurant_service.repository.FoodItemRepository;
import com.example.restaurant_service.repository.RestaurantRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RestaurantService {

    private final RestaurantRepository restaurantRepository;
    private final FoodItemRepository foodItemRepository;
    private final S3Service s3Service;
    private final CategoryRepository categoryRepository;



    @Transactional
    @CacheEvict(value = "restaurants", key = "'all'")
    public RestaurantResponse createRestaurant(CreateRestaurantRequest request,
                                                String ownerId) {
        Restaurant restaurant = RestaurantMapper.toEntity(request, ownerId);
        Restaurant saved = restaurantRepository.save(restaurant);
        return RestaurantMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "restaurants", key = "#id")
    public RestaurantResponse getRestaurant(Long id) {
        Restaurant restaurant = findRestaurantOrThrow(id);
        return RestaurantMapper.toResponse(restaurant);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "restaurants", key = "'all'")
    public List<RestaurantResponse> getAllRestaurants() {
        return restaurantRepository.findAll().stream()
                .map(RestaurantMapper::toResponse)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Transactional(readOnly = true)
    public List<RestaurantResponse> getRestaurantsByOwner(String ownerId) {
        return restaurantRepository.findByOwnerId(ownerId).stream()
                .map(RestaurantMapper::toResponse)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "restaurants", key = "#id")
    public RestaurantResponse updateRestaurant(Long id,
                                                UpdateRestaurantRequest request,
                                                String authenticatedUserId) {
        Restaurant restaurant = findRestaurantOrThrow(id);
        verifyOwnership(restaurant, authenticatedUserId);

        boolean addressChanged = !Objects.equals(restaurant.getAddress(), request.address());
        restaurant.setName(request.name());
        restaurant.setDescription(request.description());
        restaurant.setPhoneNumber(request.phoneNumber());
        restaurant.setAddress(request.address());
        restaurant.setImageUrl(request.imageUrl());
        if (request.latitude() != null && request.longitude() != null) {
            restaurant.setLatitude(request.latitude());
            restaurant.setLongitude(request.longitude());
        } else if (addressChanged) {
            restaurant.setLatitude(request.latitude());
            restaurant.setLongitude(request.longitude());
        }

        Restaurant saved = restaurantRepository.save(restaurant);
        return RestaurantMapper.toResponse(saved);
    }

    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "restaurants", key = "#id")
    public void deleteRestaurant(Long id, String authenticatedUserId) {
        Restaurant restaurant = findRestaurantOrThrow(id);
        verifyOwnership(restaurant, authenticatedUserId);

        boolean hasFoodItems = !foodItemRepository.findByRestaurantId(id).isEmpty();
        boolean hasCategories = !categoryRepository.findByRestaurantId(id).isEmpty();

        if (hasFoodItems || hasCategories) {
            throw new RestaurantHasDependentsException(id);
        }

        restaurantRepository.delete(restaurant);
    }

    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "restaurants", key = "#id")
    public RestaurantResponse updateStatus(Long id, Boolean isOpen,
                                            String authenticatedUserId) {
        Restaurant restaurant = findRestaurantOrThrow(id);
        verifyOwnership(restaurant, authenticatedUserId);

        restaurant.setIsOpen(isOpen);
        Restaurant saved = restaurantRepository.save(restaurant);
        return RestaurantMapper.toResponse(saved);
    }

    public Restaurant findRestaurantOrThrow(Long id) {
        return restaurantRepository.findById(id)
                .orElseThrow(() -> new RestaurantNotFoundException(id));
    }

    public void verifyOwnership(Restaurant restaurant, String authenticatedUserId) {
        if (!Objects.equals(restaurant.getOwnerId(), authenticatedUserId)) {
            throw new RestaurantOwnershipException(restaurant.getId());
        }
    }
    public UploadUrlResponse generateUploadUrl(@Valid UploadUrlRequest request,
                                               Long restaurantId,
                                               String userId) {

        Restaurant restaurant = findRestaurantOrThrow(restaurantId);
        verifyOwnership(restaurant, userId);
        return s3Service.generateUploadUrl(restaurant.getId(), request.contentType());
    }




}
