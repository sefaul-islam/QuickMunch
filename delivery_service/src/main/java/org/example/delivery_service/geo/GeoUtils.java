package org.example.delivery_service.geo;

import org.example.delivery_service.enums.VehicleType;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class GeoUtils {

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private GeoUtils() {
    }

    public static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);

        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(rLat1) * Math.cos(rLat2)
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        double distance = EARTH_RADIUS_KM * c;
        return roundTwoDecimals(distance);
    }

    public static Double distanceKm(BigDecimal lat1, BigDecimal lon1, BigDecimal lat2, BigDecimal lon2) {
        if (lat1 == null || lon1 == null || lat2 == null || lon2 == null) {
            return null;
        }
        return distanceKm(lat1.doubleValue(), lon1.doubleValue(), lat2.doubleValue(), lon2.doubleValue());
    }

    public static double bearingDegrees(double lat1, double lon1, double lat2, double lon2) {
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);
        double dLon = Math.toRadians(lon2 - lon1);

        double y = Math.sin(dLon) * Math.cos(rLat2);
        double x = Math.cos(rLat1) * Math.sin(rLat2)
                - Math.sin(rLat1) * Math.cos(rLat2) * Math.cos(dLon);
        double brng = Math.toDegrees(Math.atan2(y, x));
        return roundTwoDecimals((brng + 360.0) % 360.0);
    }

    public static Integer estimateEtaMinutes(Double distanceKm, VehicleType vehicleType, Double liveSpeedKmh) {
        if (distanceKm == null) {
            return null;
        }
        if (distanceKm <= 0.05) {
            return 1;
        }
        double defaultSpeed = vehicleType != null ? vehicleType.averageUrbanSpeedKmh() : 20.0;
        double effectiveSpeed = (liveSpeedKmh != null && liveSpeedKmh >= 4.0 && liveSpeedKmh <= 80.0)
                ? (liveSpeedKmh * 0.6 + defaultSpeed * 0.4)
                : defaultSpeed;
        int minutes = (int) Math.ceil((distanceKm / effectiveSpeed) * 60.0);
        return Math.max(1, minutes);
    }

    private static double roundTwoDecimals(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
