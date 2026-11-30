package org.example.apigateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CorsConfigTest {

    @Test
    void corsConfigurationSource_parsesAndTrimsCommaSeparatedOrigins() {
        CorsConfig corsConfig = new CorsConfig(" https://app.quickmunch.com , http://localhost:5173 , ");
        UrlBasedCorsConfigurationSource source = corsConfig.corsConfigurationSource();

        CorsConfiguration configuration = source.getCorsConfiguration(new MockHttpServletRequest("GET", "/api/users/me"));
        assertNotNull(configuration);
        assertEquals(List.of("https://app.quickmunch.com", "http://localhost:5173"), configuration.getAllowedOrigins());
    }
}
