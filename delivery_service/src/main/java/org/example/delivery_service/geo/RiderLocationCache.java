package org.example.delivery_service.geo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RiderLocationCache {

    record LiveLocationSnapshot(
            Long riderId,
            BigDecimal latitude,
            BigDecimal longitude,
            Double heading,
            Double speedKmh,
            Double accuracyMeters,
            LocalDateTime updatedAt
    ) {
    }

    record NearbyRiderMatch(
            Long riderId,
            BigDecimal latitude,
            BigDecimal longitude,
            double distanceKm
    ) {
    }

    void updateRiderLocation(LiveLocationSnapshot snapshot, boolean availableForDispatch);

    void markRiderUnavailableForDispatch(Long riderId);

    void removeRider(Long riderId);

    Optional<LiveLocationSnapshot> getLiveLocation(Long riderId);

    List<NearbyRiderMatch> findNearbyAvailableRiders(double latitude, double longitude, double radiusKm, int limit);
}
