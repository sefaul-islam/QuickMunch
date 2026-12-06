package org.example.delivery_service.geo;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "delivery.redis.enabled", havingValue = "false")
public class InMemoryRiderLocationCache implements RiderLocationCache {

    private final ConcurrentHashMap<Long, LiveLocationSnapshot> liveLocations = new ConcurrentHashMap<>();
    private final Set<Long> availableRiders = ConcurrentHashMap.newKeySet();

    @Override
    public void updateRiderLocation(LiveLocationSnapshot snapshot, boolean availableForDispatch) {
        liveLocations.put(snapshot.riderId(), snapshot);
        if (availableForDispatch) {
            availableRiders.add(snapshot.riderId());
        } else {
            availableRiders.remove(snapshot.riderId());
        }
    }

    @Override
    public void markRiderUnavailableForDispatch(Long riderId) {
        availableRiders.remove(riderId);
    }

    @Override
    public void removeRider(Long riderId) {
        availableRiders.remove(riderId);
        liveLocations.remove(riderId);
    }

    @Override
    public Optional<LiveLocationSnapshot> getLiveLocation(Long riderId) {
        return Optional.ofNullable(liveLocations.get(riderId));
    }

    @Override
    public List<NearbyRiderMatch> findNearbyAvailableRiders(double latitude, double longitude, double radiusKm, int limit) {
        return availableRiders.stream()
                .map(liveLocations::get)
                .filter(loc -> loc != null && loc.latitude() != null && loc.longitude() != null)
                .map(loc -> new NearbyRiderMatch(
                        loc.riderId(),
                        loc.latitude(),
                        loc.longitude(),
                        GeoUtils.distanceKm(latitude, longitude, loc.latitude().doubleValue(), loc.longitude().doubleValue())
                ))
                .filter(match -> match.distanceKm() <= radiusKm)
                .sorted(Comparator.comparingDouble(NearbyRiderMatch::distanceKm))
                .limit(limit)
                .toList();
    }

    public void clear() {
        availableRiders.clear();
        liveLocations.clear();
    }
}
