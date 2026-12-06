package org.example.delivery_service.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "geocoding")
public record GeocodingProperties(
        boolean enabled,
        String googleMapsApiKey,
        String googleMapsBaseUrl,
        String nominatimBaseUrl,
        String nominatimUserAgent,
        int timeoutMs
) {
    public GeocodingProperties {
        if (googleMapsBaseUrl == null || googleMapsBaseUrl.isBlank()) {
            googleMapsBaseUrl = "https://maps.googleapis.com";
        }
        if (nominatimBaseUrl == null || nominatimBaseUrl.isBlank()) {
            nominatimBaseUrl = "https://nominatim.openstreetmap.org";
        }
        if (nominatimUserAgent == null || nominatimUserAgent.isBlank()) {
            nominatimUserAgent = "QuickMunch/1.0";
        }
        if (timeoutMs <= 0) {
            timeoutMs = 4000;
        }
    }

    public boolean hasGoogleMapsApiKey() {
        return googleMapsApiKey != null && !googleMapsApiKey.isBlank();
    }

    public String activeProvider() {
        if (!enabled) {
            return "disabled";
        }
        return hasGoogleMapsApiKey() ? "google" : "nominatim";
    }
}
