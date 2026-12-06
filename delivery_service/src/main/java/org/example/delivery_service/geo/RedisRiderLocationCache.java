package org.example.delivery_service.geo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "delivery.redis.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class RedisRiderLocationCache implements RiderLocationCache {

    private static final String AVAILABLE_GEO_KEY = "delivery:riders:available:geo";
    private static final String LIVE_LOCATION_KEY_PREFIX = "delivery:rider:live:";
    private static final Duration LIVE_TTL = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @Override
    public void updateRiderLocation(LiveLocationSnapshot snapshot, boolean availableForDispatch) {
        String member = String.valueOf(snapshot.riderId());
        try {
            if (availableForDispatch) {
                redisTemplate.opsForGeo().add(
                        AVAILABLE_GEO_KEY,
                        new Point(snapshot.longitude().doubleValue(), snapshot.latitude().doubleValue()),
                        member
                );
            } else {
                redisTemplate.opsForGeo().remove(AVAILABLE_GEO_KEY, member);
            }
            String payload = jsonMapper.writeValueAsString(snapshot);
            redisTemplate.opsForValue().set(LIVE_LOCATION_KEY_PREFIX + member, payload, LIVE_TTL);
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable during updateRiderLocation for rider {}: {}", snapshot.riderId(), ex.getMessage());
        }
    }

    @Override
    public void markRiderUnavailableForDispatch(Long riderId) {
        try {
            redisTemplate.opsForGeo().remove(AVAILABLE_GEO_KEY, String.valueOf(riderId));
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable during markRiderUnavailableForDispatch for rider {}: {}", riderId, ex.getMessage());
        }
    }

    @Override
    public void removeRider(Long riderId) {
        String member = String.valueOf(riderId);
        try {
            redisTemplate.opsForGeo().remove(AVAILABLE_GEO_KEY, member);
            redisTemplate.delete(LIVE_LOCATION_KEY_PREFIX + member);
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable during removeRider for rider {}: {}", riderId, ex.getMessage());
        }
    }

    @Override
    public Optional<LiveLocationSnapshot> getLiveLocation(Long riderId) {
        try {
            String raw = redisTemplate.opsForValue().get(LIVE_LOCATION_KEY_PREFIX + riderId);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(jsonMapper.readValue(raw, LiveLocationSnapshot.class));
        } catch (RuntimeException ex) {
            log.warn("Redis unavailable during getLiveLocation for rider {}: {}", riderId, ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public List<NearbyRiderMatch> findNearbyAvailableRiders(double latitude, double longitude, double radiusKm, int limit) {
        try {
            Circle searchArea = new Circle(new Point(longitude, latitude), new Distance(radiusKm, Metrics.KILOMETERS));
            RedisGeoCommands.GeoRadiusCommandArgs args = RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
                    .includeCoordinates()
                    .includeDistance()
                    .sortAscending()
                    .limit(limit);

            GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                    redisTemplate.opsForGeo().radius(AVAILABLE_GEO_KEY, searchArea, args);
            if (results == null) {
                return Collections.emptyList();
            }
            return results.getContent().stream()
                    .map(this::toMatch)
                    .filter(Optional::isPresent)
                    .map(Optional::get)
                    .toList();
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable during findNearbyAvailableRiders: {}", ex.getMessage());
            return Collections.emptyList();
        }
    }

    private Optional<NearbyRiderMatch> toMatch(GeoResult<RedisGeoCommands.GeoLocation<String>> result) {
        if (result == null || result.getContent() == null || result.getContent().getName() == null) {
            return Optional.empty();
        }
        try {
            Long riderId = Long.parseLong(result.getContent().getName());
            Point pt = result.getContent().getPoint();
            double distanceKm = result.getDistance() != null
                    ? BigDecimal.valueOf(result.getDistance().getValue()).setScale(2, RoundingMode.HALF_UP).doubleValue()
                    : 0.0;
            return Optional.of(new NearbyRiderMatch(
                    riderId,
                    pt != null ? BigDecimal.valueOf(pt.getY()).setScale(7, RoundingMode.HALF_UP) : null,
                    pt != null ? BigDecimal.valueOf(pt.getX()).setScale(7, RoundingMode.HALF_UP) : null,
                    distanceKm
            ));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }
}
