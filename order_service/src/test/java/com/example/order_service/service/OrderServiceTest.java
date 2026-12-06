package com.example.order_service.service;

import com.example.order_service.client.RestaurantServiceClient;
import com.example.order_service.client.UserServiceClient;
import com.example.order_service.dto.*;
import com.example.order_service.entity.Cart;
import com.example.order_service.entity.CartItem;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.OrderItem;
import com.example.order_service.enums.OrderStatus;
import com.example.order_service.enums.PaymentStatus;
import com.example.order_service.exception.EmptyCartException;
import com.example.order_service.exception.FoodItemNotFoundException;
import com.example.order_service.exception.FoodItemUnavailableException;
import com.example.order_service.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private UserServiceClient userServiceClient;

    @Mock
    private RestaurantServiceClient restaurantServiceClient;

    @Mock
    private OrderPersistenceService orderPersistenceService;

    @Mock
    private CartPersistenceService cartPersistenceService;

    @InjectMocks
    private OrderService orderService;

    @Captor
    private ArgumentCaptor<List<OrderItem>> orderItemsCaptor;

    private CreateOrderDTO sampleCreateOrderDto() {
        return new CreateOrderDTO(
                new DeliveryAddressDTO(
                        "Home", "123 Main St", "Dhaka", "Dhaka", "1200",
                        "BD", "Sefaul", "01700000000", "Ring bell"
                ),
                99L
        );
    }

    @Test
    void createOrder_fromCart_calculatesTotalsClearsCartAndEnqueuesAtomicallyWithoutNPlusOne() {
        CreateOrderDTO dto = sampleCreateOrderDto();

        Cart cart = Cart.builder().id(7L).userId("kc-user-1").restaurantId(10L).build();
        cart.getItems().add(CartItem.builder().id(1L).cart(cart).foodItemId(101L).quantity(2).build());
        cart.getItems().add(CartItem.builder().id(2L).cart(cart).foodItemId(102L).quantity(3).build());

        when(userServiceClient.getUserByKeycloakId("kc-user-1"))
                .thenReturn(new UserResponseDTO(1L, "kc-user-1", "user@example.com"));
        when(cartPersistenceService.findCartWithItems("kc-user-1")).thenReturn(Optional.of(cart));
        when(restaurantServiceClient.getRestaurant(10L))
                .thenReturn(new RestaurantDTO(10L, "Bistro", true, true));
        when(restaurantServiceClient.getFoodItemsMap(10L)).thenReturn(Map.of(
                101L, new FoodItemDTO(101L, 10L, 1L, "Burger", "Desc", new BigDecimal("10.00"), null, true),
                102L, new FoodItemDTO(102L, 10L, 1L, "Soda", "Desc", new BigDecimal("2.50"), null, true)
        ));

        Order savedOrder = Order.builder()
                .id(55L)
                .orderNumber("QM-12345")
                .userId("kc-user-1")
                .restaurantId(10L)
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("27.50"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("30.49"))
                .deliveryAddressId(99L)
                .createdAt(LocalDateTime.now())
                .build();
        savedOrder.getItems().add(OrderItem.builder().id(1L).foodItemId(101L).quantity(2)
                .unitPrice(new BigDecimal("10.00")).subtotal(new BigDecimal("20.00")).build());
        savedOrder.getItems().add(OrderItem.builder().id(2L).foodItemId(102L).quantity(3)
                .unitPrice(new BigDecimal("2.50")).subtotal(new BigDecimal("7.50")).build());

        when(orderPersistenceService.saveOrderAndClearCart(
                eq("kc-user-1"), eq("user@example.com"), eq(10L), eq(7L), eq(dto), eq(new BigDecimal("27.50")), anyList()
        )).thenReturn(savedOrder);

        OrderConfirmationResponse response = orderService.createOrder("kc-user-1", "user@example.com", dto);

        assertEquals(55L, response.id());
        assertEquals("QM-12345", response.orderNumber());
        assertEquals(new BigDecimal("27.50"), response.subtotal());
        assertEquals(2, response.items().size());

        verify(orderPersistenceService).saveOrderAndClearCart(
                eq("kc-user-1"), eq("user@example.com"), eq(10L), eq(7L), eq(dto),
                eq(new BigDecimal("27.50")), orderItemsCaptor.capture()
        );
        assertEquals(2, orderItemsCaptor.getValue().size());

        verify(restaurantServiceClient, times(1)).getFoodItemsMap(10L);
        verify(restaurantServiceClient, never()).getFoodItem(anyLong(), anyLong());
    }

    @Test
    void createOrder_emptyCart_throwsEmptyCartException() {
        when(userServiceClient.getUserByKeycloakId("kc-user-1"))
                .thenReturn(new UserResponseDTO(1L, "kc-user-1", "user@example.com"));
        when(cartPersistenceService.findCartWithItems("kc-user-1")).thenReturn(Optional.empty());

        assertThrows(EmptyCartException.class,
                () -> orderService.createOrder("kc-user-1", "user@example.com", sampleCreateOrderDto()));

        verifyNoInteractions(restaurantServiceClient, orderPersistenceService);
    }

    @Test
    void createOrder_unavailableCartItem_throwsFoodItemUnavailableException() {
        Cart cart = Cart.builder().id(7L).userId("kc-user-1").restaurantId(10L).build();
        cart.getItems().add(CartItem.builder().id(1L).cart(cart).foodItemId(101L).quantity(1).build());

        when(userServiceClient.getUserByKeycloakId("kc-user-1"))
                .thenReturn(new UserResponseDTO(1L, "kc-user-1", "user@example.com"));
        when(cartPersistenceService.findCartWithItems("kc-user-1")).thenReturn(Optional.of(cart));
        when(restaurantServiceClient.getRestaurant(10L))
                .thenReturn(new RestaurantDTO(10L, "Bistro", true, true));
        when(restaurantServiceClient.getFoodItemsMap(10L)).thenReturn(Map.of(
                101L, new FoodItemDTO(101L, 10L, 1L, "Burger", "Desc", new BigDecimal("10.00"), null, false)
        ));

        assertThrows(FoodItemUnavailableException.class,
                () -> orderService.createOrder("kc-user-1", "user@example.com", sampleCreateOrderDto()));

        verifyNoInteractions(orderPersistenceService);
    }

    @Test
    void createOrder_missingMenuItem_throwsFoodItemNotFoundException() {
        Cart cart = Cart.builder().id(7L).userId("kc-user-1").restaurantId(10L).build();
        cart.getItems().add(CartItem.builder().id(1L).cart(cart).foodItemId(999L).quantity(1).build());

        when(userServiceClient.getUserByKeycloakId("kc-user-1"))
                .thenReturn(new UserResponseDTO(1L, "kc-user-1", "user@example.com"));
        when(cartPersistenceService.findCartWithItems("kc-user-1")).thenReturn(Optional.of(cart));
        when(restaurantServiceClient.getRestaurant(10L))
                .thenReturn(new RestaurantDTO(10L, "Bistro", true, true));
        when(restaurantServiceClient.getFoodItemsMap(10L)).thenReturn(Map.of());

        assertThrows(FoodItemNotFoundException.class,
                () -> orderService.createOrder("kc-user-1", "user@example.com", sampleCreateOrderDto()));

        verifyNoInteractions(orderPersistenceService);
    }

    @Test
    void getOrdersByRestaurant_returnsOrdersForOwnerAndRejectsNonOwner() {
        when(restaurantServiceClient.getRestaurant(10L))
                .thenReturn(new RestaurantDTO(10L, "owner-1", "Bistro", true, true));

        Order order = Order.builder()
                .id(55L)
                .orderNumber("QM-99")
                .userId("customer-1")
                .restaurantId(10L)
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("15.00"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("17.99"))
                .items(List.of())
                .build();
        when(orderRepository.findByRestaurantIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(order));

        List<OrderConfirmationResponse> ownerOrders = orderService.getOrdersByRestaurant(10L, "owner-1", false);
        assertEquals(1, ownerOrders.size());
        assertEquals("QM-99", ownerOrders.get(0).orderNumber());

        assertThrows(AccessDeniedException.class,
                () -> orderService.getOrdersByRestaurant(10L, "other-owner", false));
    }

    @Test
    void updateOrderStatus_validTransitionByOwnerUpdatesStatusViaPersistenceService() {
        Order existing = Order.builder()
                .id(55L)
                .orderNumber("QM-99")
                .userId("customer-1")
                .restaurantId(10L)
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("15.00"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("17.99"))
                .items(List.of())
                .build();
        Order confirmed = Order.builder()
                .id(55L)
                .orderNumber("QM-99")
                .userId("customer-1")
                .restaurantId(10L)
                .status(OrderStatus.CONFIRMED)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("15.00"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("17.99"))
                .items(List.of())
                .build();

        when(orderRepository.findWithItemsById(55L)).thenReturn(Optional.of(existing));
        when(restaurantServiceClient.getRestaurant(10L))
                .thenReturn(new RestaurantDTO(10L, "owner-1", "Bistro", true, true));
        when(userServiceClient.getUserByKeycloakId("customer-1"))
                .thenReturn(new UserResponseDTO(2L, "customer-1", "customer@example.com"));
        when(orderPersistenceService.updateOrderStatusAndEnqueue(55L, OrderStatus.CONFIRMED, "customer@example.com"))
                .thenReturn(confirmed);

        OrderConfirmationResponse updated = orderService.updateOrderStatus(
                55L,
                new OrderStatusUpdateDTO(OrderStatus.CONFIRMED),
                "owner-1",
                false
        );

        assertEquals(OrderStatus.CONFIRMED, updated.status());
        verify(orderPersistenceService).updateOrderStatusAndEnqueue(55L, OrderStatus.CONFIRMED, "customer@example.com");
    }

    @Test
    void cancelOrder_delegatesAtomicallyToPersistenceService() {
        Order cancelled = Order.builder()
                .id(55L)
                .orderNumber("QM-99")
                .userId("customer-1")
                .restaurantId(10L)
                .status(OrderStatus.CANCELLED)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("15.00"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("17.99"))
                .items(List.of())
                .build();

        when(orderPersistenceService.cancelOrderByCustomerAndEnqueue(55L, "customer@example.com", "customer-1"))
                .thenReturn(cancelled);

        OrderConfirmationResponse result = orderService.cancelOrder(55L, "customer@example.com", "customer-1");
        assertEquals(OrderStatus.CANCELLED, result.status());
    }

    @Test
    void getOrderInternal_returnsOrderWithoutCustomerFilter() {
        Order order = Order.builder()
                .id(77L)
                .orderNumber("QM-INT77")
                .userId("customer-99")
                .restaurantId(10L)
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("10.00"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("12.99"))
                .items(List.of())
                .build();
        when(orderRepository.findWithItemsById(77L)).thenReturn(Optional.of(order));

        OrderConfirmationResponse res = orderService.getOrderInternal(77L);
        assertEquals(77L, res.id());
        assertEquals("customer-99", res.userId());
    }

    @Test
    void createOrder_forwardsRestaurantPickupAddressAndCoordinates() {
        Cart cart = Cart.builder().id(8L).userId("kc-user-2").restaurantId(15L).build();
        cart.getItems().add(CartItem.builder().id(1L).cart(cart).foodItemId(201L).quantity(1).build());

        CreateOrderDTO dto = new CreateOrderDTO(
                new DeliveryAddressDTO(
                        "Home", "Road 27", "Dhaka", "DH", "1209", "Bangladesh",
                        "Nadia", "01755555555", "Call on arrival",
                        new BigDecimal("23.7512345"), new BigDecimal("90.3712345")
                ),
                null
        );

        when(userServiceClient.getUserByKeycloakId("kc-user-2"))
                .thenReturn(new UserResponseDTO(2L, "kc-user-2", "nadia@example.com"));
        when(cartPersistenceService.findCartWithItems("kc-user-2")).thenReturn(Optional.of(cart));
        when(restaurantServiceClient.getRestaurant(15L))
                .thenReturn(new RestaurantDTO(
                        15L, "owner-15", "Hearth Kitchen", true, true,
                        "14 Road 71, Gulshan 2, Dhaka",
                        new BigDecimal("23.7945678"),
                        new BigDecimal("90.4145678")
                ));
        when(restaurantServiceClient.getFoodItemsMap(15L)).thenReturn(Map.of(
                201L, new FoodItemDTO(201L, 15L, 1L, "Pasta", "Desc", new BigDecimal("18.00"), null, true)
        ));

        Order savedOrder = Order.builder()
                .id(88L)
                .orderNumber("QM-88")
                .userId("kc-user-2")
                .restaurantId(15L)
                .pickupAddress("14 Road 71, Gulshan 2, Dhaka")
                .pickupLatitude(new BigDecimal("23.7945678"))
                .pickupLongitude(new BigDecimal("90.4145678"))
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("18.00"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("20.99"))
                .items(List.of())
                .build();

        when(orderPersistenceService.saveOrderAndClearCart(
                eq("kc-user-2"),
                eq("nadia@example.com"),
                eq(15L),
                eq(8L),
                eq(dto),
                eq(new BigDecimal("18.00")),
                anyList(),
                eq("14 Road 71, Gulshan 2, Dhaka"),
                eq(new BigDecimal("23.7945678")),
                eq(new BigDecimal("90.4145678"))
        )).thenReturn(savedOrder);

        OrderConfirmationResponse response = orderService.createOrder("kc-user-2", "nadia@example.com", dto);
        assertEquals(88L, response.id());
        verify(orderPersistenceService).saveOrderAndClearCart(
                eq("kc-user-2"),
                eq("nadia@example.com"),
                eq(15L),
                eq(8L),
                eq(dto),
                eq(new BigDecimal("18.00")),
                anyList(),
                eq("14 Road 71, Gulshan 2, Dhaka"),
                eq(new BigDecimal("23.7945678")),
                eq(new BigDecimal("90.4145678"))
        );
    }
}
