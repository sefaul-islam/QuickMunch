package org.example.delivery_service.service;

import lombok.extern.slf4j.Slf4j;
import org.example.delivery_service.config.GeocodingProperties;
import org.example.delivery_service.dto.PlaceSuggestionDTO;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
@Slf4j
public class GeocodingService {

    private static final int MAX_SUGGESTIONS = 5;
    private static final int COORD_SCALE = 7;

    private final GeocodingProperties properties;
    private final RestClient restClient;
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    public GeocodingService(
            GeocodingProperties properties,
            @Qualifier("geocodingRestClient") RestClient restClient
    ) {
        this.properties = properties;
        this.restClient = restClient;
    }

    public String getActiveProvider() {
        return properties.activeProvider();
    }

    public boolean isEnabled() {
        return properties.enabled();
    }

    /**
     * Returns address suggestions for a free-text query.
     * Uses Google Maps Places Autocomplete API when GOOGLE_MAPS_API_KEY is configured,
     * otherwise falls back to OpenStreetMap Nominatim search.
     */
    public List<PlaceSuggestionDTO> autocomplete(String query, Double biasLat, Double biasLng, String sessionToken) {
        if (!properties.enabled() || query == null || query.trim().length() < 2) {
            return Collections.emptyList();
        }
        String sanitizedQuery = query.trim();
        if (sanitizedQuery.length() > 200) {
            sanitizedQuery = sanitizedQuery.substring(0, 200);
        }

        if (properties.hasGoogleMapsApiKey()) {
            return autocompleteWithGoogle(sanitizedQuery, biasLat, biasLng, sessionToken);
        }
        return searchWithNominatim(sanitizedQuery, MAX_SUGGESTIONS);
    }

    /**
     * Resolves full address components and exact latitude/longitude for a placeId.
     * Primarily used after a user selects a Google Maps Places Autocomplete prediction.
     */
    public Optional<PlaceSuggestionDTO> getPlaceDetails(String placeId, String sessionToken) {
        if (!properties.enabled() || placeId == null || placeId.isBlank()) {
            return Optional.empty();
        }
        String trimmedId = placeId.trim();
        if (properties.hasGoogleMapsApiKey() && !trimmedId.startsWith("osm:")) {
            return placeDetailsWithGoogle(trimmedId, sessionToken);
        }
        return Optional.empty();
    }

    /**
     * Converts a text address into structured address details + exact latitude/longitude.
     */
    public Optional<PlaceSuggestionDTO> geocodeAddress(String address) {
        if (!properties.enabled() || address == null || address.isBlank()) {
            return Optional.empty();
        }
        String sanitized = address.trim();
        if (sanitized.length() > 300) {
            sanitized = sanitized.substring(0, 300);
        }

        if (properties.hasGoogleMapsApiKey()) {
            return geocodeWithGoogle(sanitized);
        }
        List<PlaceSuggestionDTO> results = searchWithNominatim(sanitized, 1);
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    /**
     * Converts a GPS coordinate pair into a human-readable structured address.
     */
    public Optional<PlaceSuggestionDTO> reverseGeocode(double latitude, double longitude) {
        if (!properties.enabled()
                || latitude < -90.0 || latitude > 90.0
                || longitude < -180.0 || longitude > 180.0) {
            return Optional.empty();
        }

        if (properties.hasGoogleMapsApiKey()) {
            return reverseGeocodeWithGoogle(latitude, longitude);
        }
        return reverseGeocodeWithNominatim(latitude, longitude);
    }

    // ── Google Maps Places & Geocoding API ──────────────────────────────────

    private List<PlaceSuggestionDTO> autocompleteWithGoogle(
            String query,
            Double biasLat,
            Double biasLng,
            String sessionToken
    ) {
        try {
            UriComponentsBuilder builder = UriComponentsBuilder
                    .fromUriString(stripTrailingSlash(properties.googleMapsBaseUrl()) + "/maps/api/place/autocomplete/json")
                    .queryParam("input", query)
                    .queryParam("types", "geocode")
                    .queryParam("key", properties.googleMapsApiKey());

            if (biasLat != null && biasLng != null
                    && biasLat >= -90.0 && biasLat <= 90.0
                    && biasLng >= -180.0 && biasLng <= 180.0) {
                builder.queryParam("location", biasLat + "," + biasLng);
                builder.queryParam("radius", 25000);
            }
            if (sessionToken != null && !sessionToken.isBlank()) {
                builder.queryParam("sessiontoken", sessionToken.trim());
            }

            URI uri = builder.encode().build().toUri();
            String body = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(String.class);

            if (body == null || body.isBlank()) {
                return Collections.emptyList();
            }

            JsonNode root = jsonMapper.readTree(body);
            String status = root.path("status").asString("");
            if (!"OK".equals(status) && !"ZERO_RESULTS".equals(status)) {
                log.warn("Google Places Autocomplete returned status={} error={}",
                        status, root.path("error_message").asString(""));
                return Collections.emptyList();
            }

            JsonNode predictions = root.path("predictions");
            if (!predictions.isArray()) {
                return Collections.emptyList();
            }

            List<PlaceSuggestionDTO> results = new ArrayList<>();
            for (JsonNode prediction : predictions) {
                if (results.size() >= MAX_SUGGESTIONS) {
                    break;
                }
                String placeId = prediction.path("place_id").asString("");
                String description = prediction.path("description").asString("");
                if (placeId.isBlank() || description.isBlank()) {
                    continue;
                }
                JsonNode formatting = prediction.path("structured_formatting");
                String mainText = nonBlankOr(formatting.path("main_text").asString(""), description);
                String secondaryText = formatting.path("secondary_text").asString("");

                results.add(new PlaceSuggestionDTO(
                        placeId,
                        "google",
                        description,
                        mainText,
                        secondaryText.isBlank() ? null : secondaryText,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null
                ));
            }
            return results;
        } catch (RuntimeException ex) {
            log.warn("Google Places Autocomplete lookup failed: {}", ex.getClass().getSimpleName());
            return Collections.emptyList();
        }
    }

    private Optional<PlaceSuggestionDTO> placeDetailsWithGoogle(String placeId, String sessionToken) {
        try {
            UriComponentsBuilder builder = UriComponentsBuilder
                    .fromUriString(stripTrailingSlash(properties.googleMapsBaseUrl()) + "/maps/api/place/details/json")
                    .queryParam("place_id", placeId)
                    .queryParam("fields", "place_id,formatted_address,name,geometry,address_components")
                    .queryParam("key", properties.googleMapsApiKey());

            if (sessionToken != null && !sessionToken.isBlank()) {
                builder.queryParam("sessiontoken", sessionToken.trim());
            }

            URI uri = builder.encode().build().toUri();
            String body = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(String.class);

            if (body == null || body.isBlank()) {
                return Optional.empty();
            }

            JsonNode root = jsonMapper.readTree(body);
            String status = root.path("status").asString("");
            if (!"OK".equals(status)) {
                log.warn("Google Place Details returned status={}", status);
                return Optional.empty();
            }

            JsonNode result = root.path("result");
            return parseGooglePlaceNode(result, placeId);
        } catch (RuntimeException ex) {
            log.warn("Google Place Details lookup failed: {}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<PlaceSuggestionDTO> geocodeWithGoogle(String address) {
        try {
            URI uri = UriComponentsBuilder
                    .fromUriString(stripTrailingSlash(properties.googleMapsBaseUrl()) + "/maps/api/geocode/json")
                    .queryParam("address", address)
                    .queryParam("key", properties.googleMapsApiKey())
                    .encode()
                    .build()
                    .toUri();

            String body = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(String.class);

            return parseFirstGoogleGeocodeResult(body);
        } catch (RuntimeException ex) {
            log.warn("Google Geocoding lookup failed: {}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<PlaceSuggestionDTO> reverseGeocodeWithGoogle(double latitude, double longitude) {
        try {
            URI uri = UriComponentsBuilder
                    .fromUriString(stripTrailingSlash(properties.googleMapsBaseUrl()) + "/maps/api/geocode/json")
                    .queryParam("latlng", latitude + "," + longitude)
                    .queryParam("key", properties.googleMapsApiKey())
                    .encode()
                    .build()
                    .toUri();

            String body = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(String.class);

            return parseFirstGoogleGeocodeResult(body);
        } catch (RuntimeException ex) {
            log.warn("Google Reverse Geocoding lookup failed: {}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<PlaceSuggestionDTO> parseFirstGoogleGeocodeResult(String body) {
        if (body == null || body.isBlank()) {
            return Optional.empty();
        }
        JsonNode root = jsonMapper.readTree(body);
        String status = root.path("status").asString("");
        if (!"OK".equals(status)) {
            return Optional.empty();
        }
        JsonNode results = root.path("results");
        if (!results.isArray() || results.isEmpty()) {
            return Optional.empty();
        }
        return parseGooglePlaceNode(results.get(0), null);
    }

    private Optional<PlaceSuggestionDTO> parseGooglePlaceNode(JsonNode node, String fallbackPlaceId) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return Optional.empty();
        }
        JsonNode location = node.path("geometry").path("location");
        BigDecimal lat = parseCoordinate(location.path("lat"));
        BigDecimal lng = parseCoordinate(location.path("lng"));
        if (lat == null || lng == null) {
            return Optional.empty();
        }

        String placeId = nonBlankOr(node.path("place_id").asString(""), fallbackPlaceId);
        String formattedAddress = node.path("formatted_address").asString("");
        String name = node.path("name").asString("");

        String streetNumber = "";
        String route = "";
        String subpremise = "";
        String neighborhood = "";
        String city = "";
        String state = "";
        String postalCode = "";
        String country = "";

        JsonNode components = node.path("address_components");
        if (components.isArray()) {
            for (JsonNode comp : components) {
                String longName = comp.path("long_name").asString("");
                String shortName = comp.path("short_name").asString("");
                JsonNode types = comp.path("types");
                if (!types.isArray()) {
                    continue;
                }
                for (JsonNode typeNode : types) {
                    String type = typeNode.asString("");
                    switch (type) {
                        case "street_number" -> streetNumber = longName;
                        case "route" -> route = longName;
                        case "subpremise" -> subpremise = longName;
                        case "neighborhood", "sublocality_level_2" -> {
                            if (neighborhood.isBlank()) neighborhood = longName;
                        }
                        case "locality", "postal_town" -> city = longName;
                        case "sublocality_level_1", "sublocality", "administrative_area_level_2" -> {
                            if (city.isBlank()) city = longName;
                        }
                        case "administrative_area_level_1" -> state = nonBlankOr(shortName, longName);
                        case "postal_code" -> postalCode = longName;
                        case "country" -> country = longName;
                        default -> {
                        }
                    }
                }
            }
        }

        String street = joinNonBlank(" ", streetNumber, route);
        if (street.isBlank()) {
            street = nonBlankOr(name, nonBlankOr(neighborhood, formattedAddress.split(",")[0].trim()));
        } else if (!subpremise.isBlank()) {
            street = street + " #" + subpremise;
        }

        String displayName = nonBlankOr(formattedAddress, joinNonBlank(", ", street, city, state, country));
        String mainText = nonBlankOr(name, nonBlankOr(street, displayName));
        String secondaryText = joinNonBlank(", ", city, state, country);

        return Optional.of(new PlaceSuggestionDTO(
                placeId,
                "google",
                displayName,
                mainText,
                secondaryText.isBlank() ? null : secondaryText,
                blankToNull(street),
                blankToNull(city),
                blankToNull(state),
                blankToNull(postalCode),
                blankToNull(country),
                lat,
                lng
        ));
    }

    // ── OpenStreetMap Nominatim Fallback ────────────────────────────────────

    private List<PlaceSuggestionDTO> searchWithNominatim(String query, int limit) {
        try {
            URI uri = UriComponentsBuilder
                    .fromUriString(stripTrailingSlash(properties.nominatimBaseUrl()) + "/search")
                    .queryParam("q", query)
                    .queryParam("format", "jsonv2")
                    .queryParam("addressdetails", 1)
                    .queryParam("limit", limit)
                    .encode()
                    .build()
                    .toUri();

            String body = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.USER_AGENT, properties.nominatimUserAgent())
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(String.class);

            if (body == null || body.isBlank()) {
                return Collections.emptyList();
            }

            JsonNode root = jsonMapper.readTree(body);
            if (!root.isArray()) {
                return Collections.emptyList();
            }

            List<PlaceSuggestionDTO> results = new ArrayList<>();
            for (JsonNode item : root) {
                parseNominatimNode(item).ifPresent(results::add);
            }
            return results;
        } catch (RuntimeException ex) {
            log.warn("Nominatim search failed: {}", ex.getClass().getSimpleName());
            return Collections.emptyList();
        }
    }

    private Optional<PlaceSuggestionDTO> reverseGeocodeWithNominatim(double latitude, double longitude) {
        try {
            URI uri = UriComponentsBuilder
                    .fromUriString(stripTrailingSlash(properties.nominatimBaseUrl()) + "/reverse")
                    .queryParam("lat", latitude)
                    .queryParam("lon", longitude)
                    .queryParam("format", "jsonv2")
                    .queryParam("addressdetails", 1)
                    .encode()
                    .build()
                    .toUri();

            String body = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.USER_AGENT, properties.nominatimUserAgent())
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(String.class);

            if (body == null || body.isBlank()) {
                return Optional.empty();
            }
            JsonNode root = jsonMapper.readTree(body);
            return parseNominatimNode(root);
        } catch (RuntimeException ex) {
            log.warn("Nominatim reverse geocode failed: {}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<PlaceSuggestionDTO> parseNominatimNode(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return Optional.empty();
        }
        BigDecimal lat = parseCoordinate(node.path("lat"));
        BigDecimal lng = parseCoordinate(node.path("lon"));
        if (lat == null || lng == null) {
            return Optional.empty();
        }

        String osmPlaceId = node.path("place_id").asString("");
        String displayName = node.path("display_name").asString("");
        String name = node.path("name").asString("");
        JsonNode addr = node.path("address");

        String houseNumber = addr.path("house_number").asString("");
        String road = firstNonBlank(
                addr.path("road").asString(""),
                addr.path("pedestrian").asString(""),
                addr.path("residential").asString(""),
                addr.path("neighbourhood").asString(""),
                addr.path("suburb").asString("")
        );
        String street = joinNonBlank(" ", houseNumber, road);
        if (street.isBlank()) {
            street = firstNonBlank(name, displayName.split(",")[0].trim());
        }

        String city = firstNonBlank(
                addr.path("city").asString(""),
                addr.path("town").asString(""),
                addr.path("village").asString(""),
                addr.path("municipality").asString(""),
                addr.path("city_district").asString(""),
                addr.path("county").asString("")
        );
        String state = firstNonBlank(
                addr.path("state").asString(""),
                addr.path("region").asString("")
        );
        String postalCode = addr.path("postcode").asString("");
        String country = addr.path("country").asString("");

        String mainText = firstNonBlank(name, street, displayName);
        String secondaryText = joinNonBlank(", ", city, state, country);

        return Optional.of(new PlaceSuggestionDTO(
                osmPlaceId.isBlank() ? "osm:" + lat + "," + lng : "osm:" + osmPlaceId,
                "nominatim",
                nonBlankOr(displayName, joinNonBlank(", ", street, city, state, country)),
                mainText,
                secondaryText.isBlank() ? null : secondaryText,
                blankToNull(street),
                blankToNull(city),
                blankToNull(state),
                blankToNull(postalCode),
                blankToNull(country),
                lat,
                lng
        ));
    }

    // ── Formatting Helpers ──────────────────────────────────────────────────

    private static BigDecimal parseCoordinate(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        try {
            BigDecimal val;
            if (node.isNumber()) {
                val = node.decimalValue();
            } else {
                String text = node.asString("").trim();
                if (text.isEmpty()) {
                    return null;
                }
                val = new BigDecimal(text);
            }
            return val.setScale(COORD_SCALE, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String nonBlankOr(String candidate, String fallback) {
        return candidate != null && !candidate.isBlank() ? candidate : (fallback != null ? fallback : "");
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static String joinNonBlank(String delimiter, String... parts) {
        List<String> valid = new ArrayList<>();
        for (String part : parts) {
            if (part != null && !part.isBlank()) {
                valid.add(part.trim());
            }
        }
        return String.join(delimiter, valid);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
