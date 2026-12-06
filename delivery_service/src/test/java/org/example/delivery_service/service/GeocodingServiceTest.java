package org.example.delivery_service.service;

import org.example.delivery_service.config.GeocodingProperties;
import org.example.delivery_service.dto.PlaceSuggestionDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeocodingServiceTest {

    @Test
    @DisplayName("Google Maps Places Autocomplete + Place Details parses coordinates and address components")
    void googleMapsAutocompleteAndDetails() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        GeocodingProperties props = new GeocodingProperties(
                true,
                "test-google-key",
                "https://maps.googleapis.com",
                "https://nominatim.openstreetmap.org",
                "QuickMunch/1.0",
                3000
        );
        GeocodingService service = new GeocodingService(props, builder.build());

        assertEquals("google", service.getActiveProvider());

        server.expect(requestTo(containsString("/maps/api/place/autocomplete/json")))
                .andExpect(requestTo(containsString("input=Gulshan")))
                .andExpect(requestTo(containsString("sessiontoken=sess-123")))
                .andExpect(requestTo(containsString("key=test-google-key")))
                .andRespond(withSuccess("""
                        {
                          "status": "OK",
                          "predictions": [
                            {
                              "place_id": "ChIJGulshan2",
                              "description": "Road 71, Gulshan 2, Dhaka 1212, Bangladesh",
                              "structured_formatting": {
                                "main_text": "Road 71, Gulshan 2",
                                "secondary_text": "Dhaka 1212, Bangladesh"
                              }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        server.expect(requestTo(containsString("/maps/api/place/details/json")))
                .andExpect(requestTo(containsString("place_id=ChIJGulshan2")))
                .andExpect(requestTo(containsString("sessiontoken=sess-123")))
                .andRespond(withSuccess("""
                        {
                          "status": "OK",
                          "result": {
                            "place_id": "ChIJGulshan2",
                            "name": "Road 71",
                            "formatted_address": "14 Road 71, Gulshan 2, Dhaka 1212, Bangladesh",
                            "geometry": {
                              "location": {
                                "lat": 23.7945123,
                                "lng": 90.4143219
                              }
                            },
                            "address_components": [
                              { "long_name": "14", "short_name": "14", "types": ["street_number"] },
                              { "long_name": "Road 71", "short_name": "Rd 71", "types": ["route"] },
                              { "long_name": "Dhaka", "short_name": "Dhaka", "types": ["locality"] },
                              { "long_name": "Dhaka Division", "short_name": "DH", "types": ["administrative_area_level_1"] },
                              { "long_name": "1212", "short_name": "1212", "types": ["postal_code"] },
                              { "long_name": "Bangladesh", "short_name": "BD", "types": ["country"] }
                            ]
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        List<PlaceSuggestionDTO> suggestions = service.autocomplete("Gulshan", 23.79, 90.41, "sess-123");
        assertEquals(1, suggestions.size());
        PlaceSuggestionDTO first = suggestions.get(0);
        assertEquals("ChIJGulshan2", first.placeId());
        assertEquals("google", first.provider());
        assertEquals("Road 71, Gulshan 2", first.mainText());
        assertNull(first.latitude());

        Optional<PlaceSuggestionDTO> detailsOpt = service.getPlaceDetails("ChIJGulshan2", "sess-123");
        assertTrue(detailsOpt.isPresent());
        PlaceSuggestionDTO details = detailsOpt.get();
        assertEquals("14 Road 71", details.street());
        assertEquals("Dhaka", details.city());
        assertEquals("DH", details.state());
        assertEquals("1212", details.postalCode());
        assertEquals("Bangladesh", details.country());
        assertEquals(new BigDecimal("23.7945123"), details.latitude());
        assertEquals(new BigDecimal("90.4143219"), details.longitude());

        server.verify();
    }

    @Test
    @DisplayName("Google Maps Geocoding API resolves text address to coordinates")
    void googleMapsGeocodeAddress() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        GeocodingProperties props = new GeocodingProperties(
                true,
                "test-google-key",
                "https://maps.googleapis.com",
                "https://nominatim.openstreetmap.org",
                "QuickMunch/1.0",
                3000
        );
        GeocodingService service = new GeocodingService(props, builder.build());

        server.expect(requestTo(containsString("/maps/api/geocode/json")))
                .andExpect(requestTo(containsString("address=")))
                .andRespond(withSuccess("""
                        {
                          "status": "OK",
                          "results": [
                            {
                              "place_id": "ChIJDhanmondi",
                              "formatted_address": "27 Dhanmondi, Dhaka 1209, Bangladesh",
                              "geometry": { "location": { "lat": 23.7465, "lng": 90.3760 } },
                              "address_components": [
                                { "long_name": "27", "short_name": "27", "types": ["street_number"] },
                                { "long_name": "Dhanmondi", "short_name": "Dhanmondi", "types": ["route"] },
                                { "long_name": "Dhaka", "short_name": "Dhaka", "types": ["locality"] },
                                { "long_name": "1209", "short_name": "1209", "types": ["postal_code"] },
                                { "long_name": "Bangladesh", "short_name": "BD", "types": ["country"] }
                              ]
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        Optional<PlaceSuggestionDTO> geocoded = service.geocodeAddress("27 Dhanmondi, Dhaka");
        assertTrue(geocoded.isPresent());
        assertEquals(new BigDecimal("23.7465000"), geocoded.get().latitude());
        assertEquals(new BigDecimal("90.3760000"), geocoded.get().longitude());
        assertEquals("1209", geocoded.get().postalCode());
        server.verify();
    }

    @Test
    @DisplayName("Falls back to OpenStreetMap Nominatim when GOOGLE_MAPS_API_KEY is blank")
    void nominatimFallbackWhenGoogleKeyIsBlank() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        GeocodingProperties props = new GeocodingProperties(
                true,
                "",
                "https://maps.googleapis.com",
                "https://nominatim.openstreetmap.org",
                "QuickMunch/1.0",
                3000
        );
        GeocodingService service = new GeocodingService(props, builder.build());

        assertEquals("nominatim", service.getActiveProvider());

        server.expect(requestTo(containsString("/search?q=Banani")))
                .andExpect(header(HttpHeaders.USER_AGENT, "QuickMunch/1.0"))
                .andRespond(withSuccess("""
                        [
                          {
                            "place_id": 98765,
                            "lat": "23.7937000",
                            "lon": "90.4066000",
                            "name": "Banani Road 11",
                            "display_name": "Banani Road 11, Banani, Dhaka, 1213, Bangladesh",
                            "address": {
                              "house_number": "42",
                              "road": "Road 11",
                              "city": "Dhaka",
                              "state": "Dhaka Division",
                              "postcode": "1213",
                              "country": "Bangladesh"
                            }
                          }
                        ]
                        """, MediaType.APPLICATION_JSON));

        List<PlaceSuggestionDTO> suggestions = service.autocomplete("Banani", null, null, null);
        assertEquals(1, suggestions.size());
        PlaceSuggestionDTO item = suggestions.get(0);
        assertEquals("osm:98765", item.placeId());
        assertEquals("nominatim", item.provider());
        assertEquals("42 Road 11", item.street());
        assertEquals("Dhaka", item.city());
        assertEquals("1213", item.postalCode());
        assertEquals(new BigDecimal("23.7937000"), item.latitude());
        assertEquals(new BigDecimal("90.4066000"), item.longitude());

        server.verify();
    }

    @Test
    @DisplayName("Disabled geocoding returns empty without making any HTTP calls")
    void disabledGeocodingMakesNoRequests() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        GeocodingProperties props = new GeocodingProperties(
                false, "", "https://maps.googleapis.com", "https://nominatim.openstreetmap.org", "QuickMunch/1.0", 2000
        );
        GeocodingService service = new GeocodingService(props, builder.build());

        assertEquals("disabled", service.getActiveProvider());
        assertTrue(service.autocomplete("Gulshan", null, null, null).isEmpty());
        assertTrue(service.geocodeAddress("Gulshan 2, Dhaka").isEmpty());
        assertTrue(service.reverseGeocode(23.79, 90.40).isEmpty());
        server.verify();
    }
}
