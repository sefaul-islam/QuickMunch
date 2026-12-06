package org.example.delivery_service.controller;

import org.example.delivery_service.config.SecurityConfig;
import org.example.delivery_service.dto.DeliveryResponse;
import org.example.delivery_service.dto.DeliveryTrackingResponse;
import org.example.delivery_service.dto.RiderResponse;
import org.example.delivery_service.enums.DeliveryStatus;
import org.example.delivery_service.enums.RiderStatus;
import org.example.delivery_service.enums.VehicleType;
import org.example.delivery_service.exception.GlobalExceptionHandler;
import org.example.delivery_service.service.DeliveryService;
import org.example.delivery_service.service.RiderService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({RiderController.class, DeliveryController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class DeliveryAndRiderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RiderService riderService;

    @MockitoBean
    private DeliveryService deliveryService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("POST /api/deliveries/riders/me/location requires DELIVERY_MAN role and validates coordinates")
    void updateLocation_enforcesRoleAndBounds() throws Exception {
        // Customer role rejected with 403
        mockMvc.perform(post("/api/deliveries/riders/me/location")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": 23.75, \"longitude\": 90.38}"))
                .andExpect(status().isForbidden());

        // Invalid latitude rejected with 400
        mockMvc.perform(post("/api/deliveries/riders/me/location")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_DELIVERY_MAN"))
                                .jwt(j -> j.subject("kc-rider-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": 95.0, \"longitude\": 90.38}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.latitude").exists());

        // Valid GPS ping returns 200
        when(riderService.updateLocation(eq("kc-rider-1"), any())).thenReturn(new RiderResponse(
                1L, "kc-rider-1", "Rider One", "01700000000", VehicleType.MOTORBIKE, "DH-1",
                RiderStatus.AVAILABLE, true, new BigDecimal("23.7500000"), new BigDecimal("90.3800000"),
                90.0, 22.0, LocalDateTime.now(), 5, LocalDateTime.now()
        ));

        mockMvc.perform(post("/api/deliveries/riders/me/location")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_DELIVERY_MAN"))
                                .jwt(j -> j.subject("kc-rider-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": 23.75, \"longitude\": 90.38, \"speedKmh\": 22.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentLatitude").value(23.75));
    }

    @Test
    @DisplayName("GET /api/deliveries/order/{orderId}/tracking returns tracking snapshot for authenticated customer")
    void getTrackingByOrderId_returnsSnapshot() throws Exception {
        when(deliveryService.getTrackingByOrderId(55L, "kc-cust-1", false))
                .thenReturn(new DeliveryTrackingResponse(
                        10L, 55L, "QM-55", DeliveryStatus.IN_TRANSIT, 1L, "Rider One", "01700000000",
                        VehicleType.MOTORBIKE, "DH-1", "Kitchen", new BigDecimal("23.79"), new BigDecimal("90.40"),
                        "Road 27", new BigDecimal("23.75"), new BigDecimal("90.38"),
                        null, 2.3, 6, List.of(), LocalDateTime.now()
                ));

        mockMvc.perform(get("/api/deliveries/order/55/tracking")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("QM-55"))
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.estimatedEtaMinutes").value(6));
    }

    @Test
    @DisplayName("GET /api/deliveries/available requires DELIVERY_MAN or ADMIN role")
    void getAvailableDeliveries_enforcesRole() throws Exception {
        when(deliveryService.getAvailableDeliveries("kc-rider-1")).thenReturn(List.of(
                new DeliveryResponse(
                        10L, 55L, "QM-55", "kc-cust-1", 3L, DeliveryStatus.PENDING_ASSIGNMENT,
                        null, null, null, null, null, "Kitchen", new BigDecimal("23.79"), new BigDecimal("90.40"),
                        "Road 27", "Dhaka", "1209", "Sefaul", "01700000000", null,
                        new BigDecimal("23.75"), new BigDecimal("90.38"), 4.2, 12,
                        null, null, null, null, null, LocalDateTime.now(), LocalDateTime.now()
                )
        ));

        mockMvc.perform(get("/api/deliveries/available")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_DELIVERY_MAN"))
                                .jwt(j -> j.subject("kc-rider-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderNumber").value("QM-55"));
    }
}
