package org.example.delivery_service.geo;

import org.example.delivery_service.enums.VehicleType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GeoUtilsTest {

    @Test
    void distanceKm_calculatesHaversineAccurately() {
        // Dhaka Banani (23.7937, 90.4066) to Dhanmondi (23.7465, 90.3760) ~ 6.1 km
        double km = GeoUtils.distanceKm(23.7937, 90.4066, 23.7465, 90.3760);
        assertTrue(km > 5.5 && km < 6.7, "Expected ~6.1 km, got " + km);
        assertEquals(0.0, GeoUtils.distanceKm(23.75, 90.38, 23.75, 90.38));
    }

    @Test
    void bearingDegrees_pointsEastForPositiveLongitudeDelta() {
        double bearing = GeoUtils.bearingDegrees(23.75, 90.38, 23.75, 90.48);
        assertTrue(bearing > 85.0 && bearing < 95.0, "Expected ~90 degrees east, got " + bearing);
    }

    @Test
    void estimateEtaMinutes_scalesByVehicleTypeAndLiveSpeed() {
        Integer bikeEta = GeoUtils.estimateEtaMinutes(5.0, VehicleType.BICYCLE, null);
        Integer motorbikeEta = GeoUtils.estimateEtaMinutes(5.0, VehicleType.MOTORBIKE, null);

        assertNotNull(bikeEta);
        assertNotNull(motorbikeEta);
        assertTrue(motorbikeEta < bikeEta);
        assertEquals(1, GeoUtils.estimateEtaMinutes(0.02, VehicleType.WALKING, null));
    }
}
