package com.example.order_service.controller;

import com.example.order_service.config.SecurityConfig;
import com.example.order_service.dto.CreateOrderDTO;
import com.example.order_service.dto.OrderConfirmationResponse;
import com.example.order_service.dto.OrderItemResponse;
import com.example.order_service.dto.OrderStatusUpdateDTO;
import com.example.order_service.enums.OrderStatus;
import com.example.order_service.enums.PaymentStatus;
import com.example.order_service.exception.EmptyCartException;
import com.example.order_service.exception.GlobalExceptionHandler;
import com.example.order_service.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(OrderController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("POST /api/orders creates order from cart for authenticated customer")
    void createOrder_fromCart_returnsCreated() throws Exception {
        OrderConfirmationResponse response = new OrderConfirmationResponse(
                1L,
                "QM-ORDER123",
                "kc-user-123",
                10L,
                OrderStatus.PENDING,
                PaymentStatus.PENDING,
                new BigDecimal("20.00"),
                new BigDecimal("2.99"),
                new BigDecimal("22.99"),
                42L,
                List.of(new OrderItemResponse(5L, 101L, 2, new BigDecimal("10.00"), new BigDecimal("20.00"))),
                LocalDateTime.now()
        );

        when(orderService.createOrder(eq("kc-user-123"), eq("user@example.com"), any(CreateOrderDTO.class)))
                .thenReturn(response);

        String body = """
                {
                    "deliveryAddressId": 42,
                    "deliveryAddress": {
                        "label": "Home",
                        "street": "123 Main St",
                        "city": "Dhaka",
                        "state": "Dhaka",
                        "postalCode": "1200",
                        "country": "BD",
                        "recipientName": "Sefaul",
                        "recipientPhoneNumber": "01700000000",
                        "deliveryInstructions": "Leave at door"
                    }
                }
                """;

        mockMvc.perform(post("/api/orders")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-user-123").claim("email", "user@example.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value("QM-ORDER123"))
                .andExpect(jsonPath("$.totalAmount").value(22.99))
                .andExpect(jsonPath("$.items[0].foodItemId").value(101));
    }

    @Test
    @DisplayName("POST /api/orders returns 400 when cart is empty")
    void createOrder_emptyCart_returns400() throws Exception {
        when(orderService.createOrder(eq("kc-user-123"), eq("user@example.com"), any(CreateOrderDTO.class)))
                .thenThrow(new EmptyCartException("Cannot create an order from an empty cart"));

        String body = """
                {
                    "deliveryAddress": {
                        "street": "123 Main St",
                        "city": "Dhaka",
                        "postalCode": "1200",
                        "recipientPhoneNumber": "01700000000"
                    }
                }
                """;

        mockMvc.perform(post("/api/orders")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-user-123").claim("email", "user@example.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/orders returns 400 when deliveryAddress is missing")
    void createOrder_missingAddress_returns400() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-user-123").claim("email", "user@example.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.deliveryAddress").exists());
    }

    @Test
    @DisplayName("GET /api/orders/{orderId} returns 401 without JWT")
    void getOrder_noJwt_returns401() throws Exception {
        mockMvc.perform(get("/api/orders/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/orders/my returns authenticated user's orders and statuses")
    void getMyOrders_returnsOrdersList() throws Exception {
        OrderConfirmationResponse order = new OrderConfirmationResponse(
                1L,
                "QM-ORDER123",
                "kc-user-123",
                10L,
                OrderStatus.PREPARING,
                PaymentStatus.PENDING,
                new BigDecimal("20.00"),
                new BigDecimal("2.99"),
                new BigDecimal("22.99"),
                42L,
                List.of(new OrderItemResponse(5L, 101L, 2, new BigDecimal("10.00"), new BigDecimal("20.00"))),
                LocalDateTime.now()
        );

        when(orderService.getOrdersByUser("kc-user-123")).thenReturn(List.of(order));

        mockMvc.perform(get("/api/orders/my")
                        .with(jwt().jwt(j -> j.subject("kc-user-123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderNumber").value("QM-ORDER123"))
                .andExpect(jsonPath("$[0].status").value("PREPARING"))
                .andExpect(jsonPath("$[0].totalAmount").value(22.99));
    }

    @Test
    @DisplayName("GET /api/orders/my returns 401 without JWT")
    void getMyOrders_noJwt_returns401() throws Exception {
        mockMvc.perform(get("/api/orders/my"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/orders/restaurant/{restaurantId} returns restaurant orders for owner")
    void getRestaurantOrders_returnsOrdersList() throws Exception {
        OrderConfirmationResponse order = new OrderConfirmationResponse(
                9L,
                "QM-REST99",
                "customer-sub-1",
                10L,
                OrderStatus.PENDING,
                PaymentStatus.PENDING,
                new BigDecimal("25.00"),
                new BigDecimal("2.99"),
                new BigDecimal("27.99"),
                42L,
                List.of(new OrderItemResponse(5L, 101L, 1, new BigDecimal("25.00"), new BigDecimal("25.00"))),
                LocalDateTime.now()
        );

        when(orderService.getOrdersByRestaurant(10L, "owner-sub-1", false)).thenReturn(List.of(order));

        mockMvc.perform(get("/api/orders/restaurant/10")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_RESTAURANT_OWNER"))
                                .jwt(j -> j.subject("owner-sub-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderNumber").value("QM-REST99"))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].totalAmount").value(27.99));
    }

    @Test
    @DisplayName("PATCH /api/orders/{orderId}/status updates status for owner")
    void updateOrderStatus_returnsUpdatedOrder() throws Exception {
        OrderConfirmationResponse updated = new OrderConfirmationResponse(
                9L,
                "QM-REST99",
                "customer-sub-1",
                10L,
                OrderStatus.CONFIRMED,
                PaymentStatus.PENDING,
                new BigDecimal("25.00"),
                new BigDecimal("2.99"),
                new BigDecimal("27.99"),
                42L,
                List.of(new OrderItemResponse(5L, 101L, 1, new BigDecimal("25.00"), new BigDecimal("25.00"))),
                LocalDateTime.now()
        );

        when(orderService.updateOrderStatus(eq(9L), any(), eq("owner-sub-1"), eq(false)))
                .thenReturn(updated);

        mockMvc.perform(patch("/api/orders/9/status")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_RESTAURANT_OWNER"))
                                .jwt(j -> j.subject("owner-sub-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    @DisplayName("PATCH /api/orders/{orderId}/cancel cancels order for authenticated owner")
    void cancelOrder_returnsCancelledOrder() throws Exception {
        OrderConfirmationResponse cancelled = new OrderConfirmationResponse(
                9L,
                "QM-REST99",
                "kc-user-123",
                10L,
                OrderStatus.CANCELLED,
                PaymentStatus.PENDING,
                new BigDecimal("25.00"),
                new BigDecimal("2.99"),
                new BigDecimal("27.99"),
                42L,
                List.of(),
                LocalDateTime.now()
        );

        when(orderService.cancelOrder(9L, "user@example.com", "kc-user-123")).thenReturn(cancelled);

        mockMvc.perform(patch("/api/orders/9/cancel")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-user-123").claim("email", "user@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("PATCH /api/orders/{orderId}/confirm transitions order to CONFIRMED")
    void confirmOrder_returnsConfirmedOrder() throws Exception {
        OrderConfirmationResponse confirmed = new OrderConfirmationResponse(
                9L,
                "QM-REST99",
                "customer-sub-1",
                10L,
                OrderStatus.CONFIRMED,
                PaymentStatus.PAID,
                new BigDecimal("25.00"),
                new BigDecimal("2.99"),
                new BigDecimal("27.99"),
                42L,
                List.of(),
                LocalDateTime.now()
        );

        when(orderService.updateOrderStatus(eq(9L), eq(new OrderStatusUpdateDTO(OrderStatus.CONFIRMED)), eq("owner-sub-1"), eq(false)))
                .thenReturn(confirmed);

        mockMvc.perform(patch("/api/orders/9/confirm")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_RESTAURANT_OWNER"))
                                .jwt(j -> j.subject("owner-sub-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));
    }

    @Test
    @DisplayName("GET /api/orders/internal/{orderId} requires PAYMENT_SERVICE or ADMIN role")
    void getOrderInternal_enforcesRole() throws Exception {
        OrderConfirmationResponse order = new OrderConfirmationResponse(
                9L,
                "QM-REST99",
                "customer-sub-1",
                10L,
                OrderStatus.PENDING,
                PaymentStatus.PENDING,
                new BigDecimal("25.00"),
                new BigDecimal("2.99"),
                new BigDecimal("27.99"),
                42L,
                List.of(),
                LocalDateTime.now()
        );

        when(orderService.getOrderInternal(9L)).thenReturn(order);

        mockMvc.perform(get("/api/orders/internal/9")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("customer-sub-1"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/orders/internal/9")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_PAYMENT_SERVICE"))
                                .jwt(j -> j.subject("payment-service-sa"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("QM-REST99"));
    }

    @Test
    @DisplayName("GET /api/orders/my?status=CANCELLED filters orders by status")
    void getMyOrders_withStatusFilter_callsFilteredServiceMethod() throws Exception {
        OrderConfirmationResponse cancelled = new OrderConfirmationResponse(
                12L,
                "QM-CAN12",
                "kc-user-123",
                10L,
                OrderStatus.CANCELLED,
                PaymentStatus.PENDING,
                new BigDecimal("10.00"),
                new BigDecimal("2.99"),
                new BigDecimal("12.99"),
                42L,
                List.of(),
                LocalDateTime.now()
        );
        when(orderService.getOrdersByUserAndStatus("kc-user-123", OrderStatus.CANCELLED))
                .thenReturn(List.of(cancelled));

        mockMvc.perform(get("/api/orders/my")
                        .param("status", "CANCELLED")
                        .with(jwt().jwt(j -> j.subject("kc-user-123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderNumber").value("QM-CAN12"))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
    }
}
