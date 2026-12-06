package org.example.delivery_service.controller;

import lombok.RequiredArgsConstructor;
import org.example.delivery_service.dto.PlaceSuggestionDTO;
import org.example.delivery_service.service.GeocodingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/deliveries/places")
@RequiredArgsConstructor
public class PlacesController {

    private final GeocodingService geocodingService;

    @GetMapping("/provider")
    public ResponseEntity<Map<String, Object>> getProviderInfo() {
        return ResponseEntity.ok(Map.of(
                "provider", geocodingService.getActiveProvider(),
                "enabled", geocodingService.isEnabled()
        ));
    }

    @GetMapping("/autocomplete")
    public ResponseEntity<List<PlaceSuggestionDTO>> autocomplete(
            @RequestParam("q") String query,
            @RequestParam(value = "lat", required = false) Double lat,
            @RequestParam(value = "lng", required = false) Double lng,
            @RequestParam(value = "sessionToken", required = false) String sessionToken
    ) {
        return ResponseEntity.ok(geocodingService.autocomplete(query, lat, lng, sessionToken));
    }

    @GetMapping("/details")
    public ResponseEntity<PlaceSuggestionDTO> getPlaceDetails(
            @RequestParam("placeId") String placeId,
            @RequestParam(value = "sessionToken", required = false) String sessionToken
    ) {
        return geocodingService.getPlaceDetails(placeId, sessionToken)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/geocode")
    public ResponseEntity<PlaceSuggestionDTO> geocode(@RequestParam("address") String address) {
        return geocodingService.geocodeAddress(address)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/reverse")
    public ResponseEntity<PlaceSuggestionDTO> reverseGeocode(
            @RequestParam("lat") double lat,
            @RequestParam("lng") double lng
    ) {
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            return ResponseEntity.badRequest().build();
        }
        return geocodingService.reverseGeocode(lat, lng)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
