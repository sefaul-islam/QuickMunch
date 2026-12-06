package org.example.delivery_service.controller;

import org.example.delivery_service.config.SecurityConfig;
import org.example.delivery_service.dto.PlaceSuggestionDTO;
import org.example.delivery_service.exception.GlobalExceptionHandler;
import org.example.delivery_service.service.GeocodingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlacesController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PlacesControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GeocodingService geocodingService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("Places autocomplete & details endpoints are publicly accessible without JWT")
    void placesEndpoints_accessibleWithoutJwt() throws Exception {
        PlaceSuggestionDTO suggestion = new PlaceSuggestionDTO(
                "ChIJ123",
                "google",
                "14 Road 71, Gulshan 2, Dhaka 1212, Bangladesh",
                "14 Road 71",
                "Gulshan 2, Dhaka",
                "14 Road 71",
                "Dhaka",
                "DH",
                "1212",
                "Bangladesh",
                new BigDecimal("23.7945123"),
                new BigDecimal("90.4143219")
        );

        when(geocodingService.autocomplete("Gulshan", null, null, null))
                .thenReturn(List.of(suggestion));
        when(geocodingService.getPlaceDetails("ChIJ123", null))
                .thenReturn(Optional.of(suggestion));
        when(geocodingService.getActiveProvider()).thenReturn("google");
        when(geocodingService.isEnabled()).thenReturn(true);

        mockMvc.perform(get("/api/deliveries/places/provider"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("google"))
                .andExpect(jsonPath("$.enabled").value(true));

        mockMvc.perform(get("/api/deliveries/places/autocomplete").param("q", "Gulshan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].placeId").value("ChIJ123"))
                .andExpect(jsonPath("$[0].latitude").value(23.7945123));

        mockMvc.perform(get("/api/deliveries/places/details").param("placeId", "ChIJ123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postalCode").value("1212"))
                .andExpect(jsonPath("$.longitude").value(90.4143219));
    }

    @Test
    @DisplayName("GET /api/deliveries/places/reverse validates coordinate bounds")
    void reverseGeocode_rejectsOutOfRangeCoordinates() throws Exception {
        mockMvc.perform(get("/api/deliveries/places/reverse")
                        .param("lat", "95.0")
                        .param("lng", "90.4"))
                .andExpect(status().isBadRequest());
    }
}
