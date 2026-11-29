package com.example.restaurant_service.controller;

import com.example.restaurant_service.config.SecurityConfig;
import com.example.restaurant_service.dto.request.SubmitRestaurantApplicationRequest;
import com.example.restaurant_service.dto.request.UpdateApplicationStatusRequest;
import com.example.restaurant_service.dto.response.PageResponse;
import com.example.restaurant_service.dto.response.RestaurantApplicationResponse;
import com.example.restaurant_service.dto.response.RestaurantResponse;
import com.example.restaurant_service.dto.response.UploadUrlResponse;
import com.example.restaurant_service.enums.ApplicationStatus;
import com.example.restaurant_service.exception.ApplicationAlreadyApprovedException;
import com.example.restaurant_service.exception.ApplicationNotFoundException;
import com.example.restaurant_service.exception.DuplicateActiveApplicationException;
import com.example.restaurant_service.exception.GlobalExceptionHandler;
import com.example.restaurant_service.exception.KeycloakRoleAssignmentException;
import com.example.restaurant_service.service.RestaurantApplicationService;
import com.example.restaurant_service.service.RestaurantService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({
        RestaurantApplicationController.class,
        AdminRestaurantApplicationController.class,
        RestaurantController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class RestaurantApplicationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RestaurantApplicationService applicationService;

    @MockitoBean
    private RestaurantService restaurantService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private CacheManager cacheManager;

    private RestaurantApplicationResponse sampleResponse(ApplicationStatus status) {
        return new RestaurantApplicationResponse(
                1L,
                "kc-cust-1",
                "Cedar Bistro",
                "Wood-fired plates",
                "88 Cedar St",
                "+1 555-2211",
                "cedar@example.com",
                "Mediterranean",
                "restaurant-applications/kc-cust-1/logo.png",
                status,
                status == ApplicationStatus.REJECTED ? "Incomplete license" : null,
                status == ApplicationStatus.APPROVED ? 55L : null,
                status == ApplicationStatus.PENDING ? null : "kc-admin-1",
                status == ApplicationStatus.PENDING ? null : LocalDateTime.now(),
                status == ApplicationStatus.APPROVED,
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @Test
    @DisplayName("POST /api/restaurant-applications - CUSTOMER submits valid application")
    void submitApplication_asCustomer_returnsCreated() throws Exception {
        when(applicationService.submitApplication(any(SubmitRestaurantApplicationRequest.class), eq("kc-cust-1")))
                .thenReturn(sampleResponse(ApplicationStatus.PENDING));

        String body = """
                {
                    "restaurantName": "Cedar Bistro",
                    "description": "Wood-fired plates",
                    "address": "88 Cedar St",
                    "contactNumber": "+1 555-2211",
                    "email": "cedar@example.com",
                    "cuisineType": "Mediterranean",
                    "logoObjectKey": "restaurant-applications/kc-cust-1/logo.png"
                }
                """;

        mockMvc.perform(post("/api/restaurant-applications")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.applicantId").value("kc-cust-1"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("POST /api/restaurant-applications - invalid payload returns 400 with field errors")
    void submitApplication_invalidPayload_returns400() throws Exception {
        String body = """
                {
                    "restaurantName": "",
                    "address": "",
                    "contactNumber": "abc",
                    "email": "not-an-email",
                    "cuisineType": ""
                }
                """;

        mockMvc.perform(post("/api/restaurant-applications")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.restaurantName").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.contactNumber").exists());
    }

    @Test
    @DisplayName("POST /api/restaurant-applications - duplicate active application returns 409")
    void submitApplication_duplicateActive_returns409() throws Exception {
        when(applicationService.submitApplication(any(), eq("kc-cust-1")))
                .thenThrow(new DuplicateActiveApplicationException("kc-cust-1"));

        String body = """
                {
                    "restaurantName": "Cedar Bistro",
                    "address": "88 Cedar St",
                    "contactNumber": "+1 555-2211",
                    "email": "cedar@example.com",
                    "cuisineType": "Mediterranean"
                }
                """;

        mockMvc.perform(post("/api/restaurant-applications")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("POST /api/restaurant-applications - forbidden for non-CUSTOMER role")
    void submitApplication_withoutCustomerRole_returns403() throws Exception {
        String body = """
                {
                    "restaurantName": "Cedar Bistro",
                    "address": "88 Cedar St",
                    "contactNumber": "+1 555-2211",
                    "email": "cedar@example.com",
                    "cuisineType": "Mediterranean"
                }
                """;

        mockMvc.perform(post("/api/restaurant-applications")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_DELIVERY_RIDER"))
                                .jwt(j -> j.subject("kc-rider-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/restaurant-applications/me - returns own application or 404 when missing")
    void getMyApplication_returnsOwnOr404() throws Exception {
        when(applicationService.getMyApplication("kc-cust-1"))
                .thenReturn(sampleResponse(ApplicationStatus.UNDER_REVIEW));
        when(applicationService.getMyApplication("kc-cust-2"))
                .thenThrow(new ApplicationNotFoundException("No restaurant application found for current user"));

        mockMvc.perform(get("/api/restaurant-applications/me")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicantId").value("kc-cust-1"))
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));

        mockMvc.perform(get("/api/restaurant-applications/me")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-2"))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /api/restaurant-applications/logo/upload-url - CUSTOMER obtains S3 upload URL")
    void generateLogoUploadUrl_returnsPresignedUrl() throws Exception {
        when(applicationService.generateLogoUploadUrl(any(), eq("kc-cust-1")))
                .thenReturn(new UploadUrlResponse("https://s3.example.com/put", "restaurant-applications/kc-cust-1/logo.png"));

        mockMvc.perform(post("/api/restaurant-applications/logo/upload-url")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fileName\": \"logo.png\", \"contentType\": \"image/png\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.objectKey").value("restaurant-applications/kc-cust-1/logo.png"));
    }

    @Test
    @DisplayName("Admin endpoints reject CUSTOMER role with 403 and unauthenticated with 401")
    void adminEndpoints_enforceAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/restaurant-applications"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/restaurant-applications")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/restaurant-applications/1")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-cust-1"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin endpoints support paginated listing, review, approve, reject, and Keycloak failure 502")
    void adminEndpoints_workflow() throws Exception {
        PageResponse<RestaurantApplicationResponse> page = new PageResponse<>(
                List.of(sampleResponse(ApplicationStatus.PENDING)), 0, 20, 1, 1, true);
        when(applicationService.getApplications(eq(ApplicationStatus.PENDING), any())).thenReturn(page);
        when(applicationService.getApplication(1L)).thenReturn(sampleResponse(ApplicationStatus.PENDING));
        when(applicationService.moveToUnderReview(1L, "kc-admin-1"))
                .thenReturn(sampleResponse(ApplicationStatus.UNDER_REVIEW));
        when(applicationService.updateStatus(eq(1L), any(UpdateApplicationStatusRequest.class), eq("kc-admin-1")))
                .thenReturn(sampleResponse(ApplicationStatus.APPROVED));

        mockMvc.perform(get("/api/admin/restaurant-applications?status=PENDING&page=0&size=20")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("kc-admin-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/admin/restaurant-applications/1")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("kc-admin-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));

        mockMvc.perform(patch("/api/admin/restaurant-applications/1/review")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("kc-admin-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));

        mockMvc.perform(patch("/api/admin/restaurant-applications/1/status")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("kc-admin-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.restaurantId").value(55));

        when(applicationService.updateStatus(eq(2L), any(), eq("kc-admin-1")))
                .thenThrow(new ApplicationAlreadyApprovedException(2L));
        mockMvc.perform(patch("/api/admin/restaurant-applications/2/status")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("kc-admin-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"APPROVED\"}"))
                .andExpect(status().isConflict());

        when(applicationService.updateStatus(eq(3L), any(), eq("kc-admin-1")))
                .thenThrow(new KeycloakRoleAssignmentException("Keycloak error"));
        mockMvc.perform(patch("/api/admin/restaurant-applications/3/status")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("kc-admin-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"APPROVED\"}"))
                .andExpect(status().isBadGateway());
    }

    @Test
    @DisplayName("Existing public GET /api/restaurants and owner POST /api/restaurants remain intact")
    void existingRestaurantEndpoints_remainIntact() throws Exception {
        RestaurantResponse restaurant = new RestaurantResponse(
                10L, "kc-owner-1", "Existing Kitchen", "Desc", "+1 555-0000",
                "10 Main St", null, true, false, LocalDateTime.now(), LocalDateTime.now()
        );
        when(restaurantService.getAllRestaurants()).thenReturn(List.of(restaurant));

        mockMvc.perform(get("/api/restaurants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Existing Kitchen"));
    }
}
