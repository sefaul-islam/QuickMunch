package com.example.order_service.service;

import com.example.order_service.client.RestaurantServiceClient;
import com.example.order_service.client.UserServiceClient;
import com.example.order_service.dto.*;
import com.example.order_service.entity.Cart;
import com.example.order_service.entity.CartItem;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.OrderItem;
import com.example.order_service.enums.OrderStatus;
import com.example.order_service.exception.EmptyCartException;
import com.example.order_service.exception.FoodItemNotFoundException;
import com.example.order_service.exception.FoodItemUnavailableException;
import com.example.order_service.exception.InvalidOrderStateException;
import com.example.order_service.exception.OrderNotFoundException;
import com.example.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final UserServiceClient userServiceClient;
    private final RestaurantServiceClient restaurantServiceClient;
    private final OrderPersistenceService orderPersistenceService;
    private final CartPersistenceService cartPersistenceService;

    private UserResponseDTO getAuthenticatedUser(String keycloakId) {
        return userServiceClient.getUserByKeycloakId(keycloakId);
    }

    @PreAuthorize("hasAnyRole('CUSTOMER', 'USER', 'ADMIN')")
    public OrderConfirmationResponse createOrder(String keycloakId, String email, CreateOrderDTO dto) {
        UserResponseDTO user = getAuthenticatedUser(keycloakId);

        Cart cart = cartPersistenceService.findCartWithItems(keycloakId)
                .filter(c -> !c.getItems().isEmpty())
                .orElseThrow(() -> new EmptyCartException("Cannot create an order from an empty cart"));

        RestaurantDTO restaurant = restaurantServiceClient.getRestaurant(cart.getRestaurantId());
        if (restaurant != null && Boolean.FALSE.equals(restaurant.isActive())) {
            throw new InvalidOrderStateException("Restaurant is currently inactive");
        }

        Map<Long, FoodItemDTO> foodItemsMap = restaurantServiceClient.getFoodItemsMap(cart.getRestaurantId());

        BigDecimal subtotal = BigDecimal.ZERO;
        List<OrderItem> orderItems = new ArrayList<>(cart.getItems().size());

        for (CartItem cartItem : cart.getItems()) {
            FoodItemDTO foodItem = foodItemsMap.get(cartItem.getFoodItemId());
            if (foodItem == null) {
                throw new FoodItemNotFoundException(cartItem.getFoodItemId());
            }
            if (Boolean.FALSE.equals(foodItem.isAvailable())) {
                throw new FoodItemUnavailableException(foodItem.id(), foodItem.name());
            }
            if (foodItem.price() == null) {
                throw new IllegalStateException(
                        "Invalid food item or price for food item ID: " + cartItem.getFoodItemId()
                );
            }
            if (foodItem.price().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalStateException(
                        "Food item price cannot be negative for food item ID: " + cartItem.getFoodItemId()
                );
            }

            BigDecimal itemSubtotal = foodItem.price().multiply(BigDecimal.valueOf(cartItem.getQuantity()));
            subtotal = subtotal.add(itemSubtotal);

            OrderItem item = OrderItem.builder()
                    .foodItemId(foodItem.id())
                    .quantity(cartItem.getQuantity())
                    .unitPrice(foodItem.price())
                    .subtotal(itemSubtotal)
                    .build();

            orderItems.add(item);
        }

        String effectiveEmail = (email != null && !email.isBlank()) ? email : user.email();
        boolean hasPickupMetadata = restaurant != null && (
                (restaurant.address() != null && !restaurant.address().isBlank())
                        || restaurant.latitude() != null
                        || restaurant.longitude() != null
        );
        Order savedOrder = hasPickupMetadata
                ? orderPersistenceService.saveOrderAndClearCart(
                        user.keycloakId(),
                        effectiveEmail,
                        cart.getRestaurantId(),
                        cart.getId(),
                        dto,
                        subtotal,
                        orderItems,
                        restaurant.address(),
                        restaurant.latitude(),
                        restaurant.longitude()
                )
                : orderPersistenceService.saveOrderAndClearCart(
                        user.keycloakId(),
                        effectiveEmail,
                        cart.getRestaurantId(),
                        cart.getId(),
                        dto,
                        subtotal,
                        orderItems
                );

        return mapToResponse(savedOrder);
    }

    @Transactional(readOnly = true)
    public OrderConfirmationResponse getOrder(Long orderId, String userId) {
        Order order = orderRepository.findByIdAndUserId(orderId, userId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));
        return mapToResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderConfirmationResponse getOrderByNumber(String orderNumber, String requesterKeycloakId, boolean isAdmin) {
        Order order = orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new OrderNotFoundException("Order not found with number: " + orderNumber));
        if (!isAdmin && !order.getUserId().equals(requesterKeycloakId)) {
            throw new AccessDeniedException("You do not have permission to view this order");
        }
        return mapToResponse(order);
    }

    @PreAuthorize("hasAnyRole('PAYMENT_SERVICE', 'ADMIN')")
    @Transactional(readOnly = true)
    public OrderConfirmationResponse getOrderInternal(Long orderId) {
        Order order = orderRepository.findWithItemsById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));
        return mapToResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderConfirmationResponse> getOrdersByUser(String userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<OrderConfirmationResponse> getOrdersByUserAndStatus(String userId, OrderStatus status) {
        return orderRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status).stream()
                .map(this::mapToResponse)
                .toList();
    }

    @PreAuthorize("hasAnyRole('RESTAURANT_OWNER', 'ADMIN')")
    public List<OrderConfirmationResponse> getOrdersByRestaurant(
            Long restaurantId,
            String requesterKeycloakId,
            boolean isAdmin
    ) {
        verifyRestaurantOwnership(restaurantId, requesterKeycloakId, isAdmin);
        return orderRepository.findByRestaurantIdOrderByCreatedAtDesc(restaurantId).stream()
                .map(this::mapToResponse)
                .toList();
    }

    @PreAuthorize("hasAnyRole('RESTAURANT_OWNER', 'ADMIN')")
    public List<OrderConfirmationResponse> getOrdersByRestaurantAndStatus(
            Long restaurantId,
            OrderStatus status,
            String requesterKeycloakId,
            boolean isAdmin
    ) {
        verifyRestaurantOwnership(restaurantId, requesterKeycloakId, isAdmin);
        return orderRepository.findByRestaurantIdAndStatusOrderByCreatedAtDesc(restaurantId, status).stream()
                .map(this::mapToResponse)
                .toList();
    }

    @PreAuthorize("hasAnyRole('RESTAURANT_OWNER', 'ADMIN')")
    public OrderConfirmationResponse updateOrderStatus(
            Long orderId,
            OrderStatusUpdateDTO dto,
            String requesterKeycloakId,
            boolean isAdmin
    ) {
        Order existingOrder = orderRepository.findWithItemsById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        // Perform remote HTTP checks outside the write transaction.
        verifyRestaurantOwnership(existingOrder.getRestaurantId(), requesterKeycloakId, isAdmin);
        String customerEmail = resolveCustomerEmailSafely(existingOrder.getUserId());

        Order savedOrder = orderPersistenceService.updateOrderStatusAndEnqueue(
                orderId,
                dto.status(),
                customerEmail
        );
        return mapToResponse(savedOrder);
    }

    public OrderConfirmationResponse cancelOrder(Long orderId, String email, String userId) {
        String effectiveEmail = (email != null && !email.isBlank())
                ? email
                : resolveCustomerEmailSafely(userId);
        Order savedOrder = orderPersistenceService.cancelOrderByCustomerAndEnqueue(orderId, effectiveEmail, userId);
        return mapToResponse(savedOrder);
    }

    private void verifyRestaurantOwnership(Long restaurantId, String requesterKeycloakId, boolean isAdmin) {
        RestaurantDTO restaurant = restaurantServiceClient.getRestaurant(restaurantId);
        if (!isAdmin && (restaurant == null || restaurant.ownerId() == null
                || !restaurant.ownerId().equals(requesterKeycloakId))) {
            throw new AccessDeniedException("You do not have permission to manage orders for this restaurant");
        }
    }

    private String resolveCustomerEmailSafely(String userKeycloakId) {
        try {
            UserResponseDTO user = userServiceClient.getUserByKeycloakId(userKeycloakId);
            return user != null ? user.email() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private OrderConfirmationResponse mapToResponse(Order order) {
        List<OrderItemResponse> itemResponses = order.getItems().stream()
                .map(item -> new OrderItemResponse(
                        item.getId(),
                        item.getFoodItemId(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getSubtotal()
                ))
                .toList();

        return new OrderConfirmationResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                order.getRestaurantId(),
                order.getStatus(),
                order.getPaymentStatus(),
                order.getSubtotal(),
                order.getDeliveryFee(),
                order.getTotalAmount(),
                order.getDeliveryAddressId(),
                itemResponses,
                order.getCreatedAt()
        );
    }
}
