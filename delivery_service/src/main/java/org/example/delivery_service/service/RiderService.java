package org.example.delivery_service.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.delivery_service.dto.*;
import org.example.delivery_service.entity.Delivery;
import org.example.delivery_service.entity.DeliveryLocationPoint;
import org.example.delivery_service.entity.Rider;
import org.example.delivery_service.enums.DeliveryStatus;
import org.example.delivery_service.enums.RiderStatus;
import org.example.delivery_service.exception.InvalidDeliveryStateException;
import org.example.delivery_service.exception.RiderNotFoundException;
import org.example.delivery_service.geo.GeoUtils;
import org.example.delivery_service.geo.RiderLocationCache;
import org.example.delivery_service.repository.DeliveryLocationPointRepository;
import org.example.delivery_service.repository.DeliveryRepository;
import org.example.delivery_service.repository.RiderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class RiderService {

    private static final EnumSet<DeliveryStatus> ACTIVE_DELIVERY_STATUSES = EnumSet.of(
            DeliveryStatus.ASSIGNED,
            DeliveryStatus.ARRIVED_AT_RESTAURANT,
            DeliveryStatus.PICKED_UP,
            DeliveryStatus.IN_TRANSIT
    );

    private final RiderRepository riderRepository;
    private final DeliveryRepository deliveryRepository;
    private final DeliveryLocationPointRepository locationPointRepository;
    private final RiderLocationCache riderLocationCache;
    private final DeliveryTrackingBroadcaster trackingBroadcaster;

    @Transactional
    public RiderResponse upsertRiderProfile(String userId, UpsertRiderProfileRequest request) {
        Rider rider = riderRepository.findByUserIdForUpdate(userId)
                .map(existing -> {
                    existing.setFullName(request.fullName().trim());
                    existing.setPhoneNumber(request.phoneNumber().trim());
                    existing.setVehicleType(request.vehicleType());
                    existing.setVehiclePlateNumber(trimOrNull(request.vehiclePlateNumber()));
                    return existing;
                })
                .orElseGet(() -> Rider.builder()
                        .userId(userId)
                        .fullName(request.fullName().trim())
                        .phoneNumber(request.phoneNumber().trim())
                        .vehicleType(request.vehicleType())
                        .vehiclePlateNumber(trimOrNull(request.vehiclePlateNumber()))
                        .status(RiderStatus.OFFLINE)
                        .verified(true)
                        .totalDeliveries(0)
                        .build());

        Rider saved = riderRepository.saveAndFlush(rider);
        return toRiderResponse(saved);
    }

    @Transactional(readOnly = true)
    public RiderResponse getMyProfile(String userId) {
        Rider rider = riderRepository.findByUserId(userId)
                .orElseThrow(() -> new RiderNotFoundException("Rider profile not registered yet"));
        return toRiderResponse(rider);
    }

    @Transactional
    public RiderResponse updateShiftStatus(String userId, RiderStatus targetStatus) {
        if (targetStatus != RiderStatus.AVAILABLE && targetStatus != RiderStatus.OFFLINE) {
            throw new InvalidDeliveryStateException("Riders can only switch between AVAILABLE and OFFLINE");
        }

        Rider rider = riderRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new RiderNotFoundException("Rider profile not registered yet"));

        if (rider.getStatus() == RiderStatus.SUSPENDED) {
            throw new InvalidDeliveryStateException("Suspended riders cannot change shift status");
        }
        if (rider.getStatus() == RiderStatus.ON_DELIVERY) {
            throw new InvalidDeliveryStateException("Cannot change shift status while an active delivery is in progress");
        }

        rider.setStatus(targetStatus);
        Rider saved = riderRepository.saveAndFlush(rider);

        if (targetStatus == RiderStatus.AVAILABLE
                && saved.getCurrentLatitude() != null
                && saved.getCurrentLongitude() != null) {
            riderLocationCache.updateRiderLocation(new RiderLocationCache.LiveLocationSnapshot(
                    saved.getId(),
                    saved.getCurrentLatitude(),
                    saved.getCurrentLongitude(),
                    saved.getCurrentHeading(),
                    saved.getCurrentSpeedKmh(),
                    null,
                    saved.getLastLocationAt() != null ? saved.getLastLocationAt() : LocalDateTime.now()
            ), true);
        } else if (targetStatus == RiderStatus.OFFLINE) {
            riderLocationCache.markRiderUnavailableForDispatch(saved.getId());
        }

        return toRiderResponse(saved);
    }

    @Transactional
    public RiderResponse updateLocation(String userId, UpdateRiderLocationRequest request) {
        Rider rider = riderRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new RiderNotFoundException("Rider profile not registered yet"));

        BigDecimal newLat = request.latitude().setScale(7, RoundingMode.HALF_UP);
        BigDecimal newLng = request.longitude().setScale(7, RoundingMode.HALF_UP);
        LocalDateTime now = LocalDateTime.now();

        Double heading = request.heading();
        if (heading == null && rider.getCurrentLatitude() != null && rider.getCurrentLongitude() != null) {
            double movedKm = GeoUtils.distanceKm(
                    rider.getCurrentLatitude().doubleValue(),
                    rider.getCurrentLongitude().doubleValue(),
                    newLat.doubleValue(),
                    newLng.doubleValue()
            );
            if (movedKm >= 0.01) {
                heading = GeoUtils.bearingDegrees(
                        rider.getCurrentLatitude().doubleValue(),
                        rider.getCurrentLongitude().doubleValue(),
                        newLat.doubleValue(),
                        newLng.doubleValue()
                );
            } else {
                heading = rider.getCurrentHeading();
            }
        }

        rider.setCurrentLatitude(newLat);
        rider.setCurrentLongitude(newLng);
        rider.setCurrentHeading(heading);
        rider.setCurrentSpeedKmh(request.speedKmh());
        rider.setLastLocationAt(now);

        Rider savedRider = riderRepository.saveAndFlush(rider);

        riderLocationCache.updateRiderLocation(new RiderLocationCache.LiveLocationSnapshot(
                savedRider.getId(),
                newLat,
                newLng,
                heading,
                request.speedKmh(),
                request.accuracyMeters(),
                now
        ), savedRider.getStatus() == RiderStatus.AVAILABLE);

        // If rider has an active delivery, persist GPS breadcrumb, recompute distance/ETA, and push SSE update.
        Optional<Delivery> activeDeliveryOpt = deliveryRepository
                .findFirstByRiderIdAndStatusInOrderByAssignedAtDesc(savedRider.getId(), ACTIVE_DELIVERY_STATUSES);

        if (activeDeliveryOpt.isPresent()) {
            Delivery delivery = activeDeliveryOpt.get();
            locationPointRepository.save(DeliveryLocationPoint.builder()
                    .delivery(delivery)
                    .rider(savedRider)
                    .latitude(newLat)
                    .longitude(newLng)
                    .heading(heading)
                    .speedKmh(request.speedKmh())
                    .accuracyMeters(request.accuracyMeters())
                    .recordedAt(now)
                    .build());

            Double remainingDistanceKm = computeRemainingDistanceKm(delivery, newLat, newLng);
            Integer etaMinutes = GeoUtils.estimateEtaMinutes(
                    remainingDistanceKm, savedRider.getVehicleType(), request.speedKmh()
            );
            delivery.setEstimatedDistanceKm(remainingDistanceKm);
            delivery.setEstimatedEtaMinutes(etaMinutes);
            deliveryRepository.saveAndFlush(delivery);

            trackingBroadcaster.broadcastUpdate(new LiveTrackingUpdate(
                    "LOCATION_UPDATED",
                    delivery.getId(),
                    delivery.getOrderId(),
                    delivery.getOrderNumber(),
                    delivery.getStatus(),
                    savedRider.getId(),
                    newLat,
                    newLng,
                    heading,
                    request.speedKmh(),
                    request.accuracyMeters(),
                    remainingDistanceKm,
                    etaMinutes,
                    now
            ));
        }

        return toRiderResponse(savedRider);
    }

    @Transactional(readOnly = true)
    public List<NearbyRiderResponse> findNearbyAvailableRiders(
            double latitude,
            double longitude,
            double radiusKm,
            int limit
    ) {
        double clampedRadius = Math.max(0.5, Math.min(radiusKm, 50.0));
        int clampedLimit = Math.max(1, Math.min(limit, 50));

        List<RiderLocationCache.NearbyRiderMatch> geoMatches =
                riderLocationCache.findNearbyAvailableRiders(latitude, longitude, clampedRadius, clampedLimit);

        if (!geoMatches.isEmpty()) {
            List<Long> riderIds = geoMatches.stream().map(RiderLocationCache.NearbyRiderMatch::riderId).toList();
            Map<Long, Rider> ridersById = new HashMap<>();
            riderRepository.findAllById(riderIds).forEach(r -> {
                if (r.getStatus() == RiderStatus.AVAILABLE && r.isVerified()) {
                    ridersById.put(r.getId(), r);
                }
            });

            List<NearbyRiderResponse> resolved = new ArrayList<>();
            for (RiderLocationCache.NearbyRiderMatch match : geoMatches) {
                Rider rider = ridersById.get(match.riderId());
                if (rider != null) {
                    resolved.add(new NearbyRiderResponse(
                            rider.getId(),
                            rider.getFullName(),
                            rider.getPhoneNumber(),
                            rider.getVehicleType(),
                            match.latitude() != null ? match.latitude() : rider.getCurrentLatitude(),
                            match.longitude() != null ? match.longitude() : rider.getCurrentLongitude(),
                            match.distanceKm()
                    ));
                }
            }
            if (!resolved.isEmpty()) {
                return resolved;
            }
        }

        // Database fallback when Redis geo cache is empty or unavailable.
        return riderRepository.findByStatusAndVerifiedTrue(RiderStatus.AVAILABLE).stream()
                .filter(r -> r.getCurrentLatitude() != null && r.getCurrentLongitude() != null)
                .map(r -> {
                    double dist = GeoUtils.distanceKm(
                            latitude, longitude,
                            r.getCurrentLatitude().doubleValue(),
                            r.getCurrentLongitude().doubleValue()
                    );
                    return new NearbyRiderResponse(
                            r.getId(),
                            r.getFullName(),
                            r.getPhoneNumber(),
                            r.getVehicleType(),
                            r.getCurrentLatitude(),
                            r.getCurrentLongitude(),
                            dist
                    );
                })
                .filter(r -> r.distanceKm() <= clampedRadius)
                .sorted(Comparator.comparingDouble(NearbyRiderResponse::distanceKm))
                .limit(clampedLimit)
                .toList();
    }

    public Double computeRemainingDistanceKm(Delivery delivery, BigDecimal riderLat, BigDecimal riderLng) {
        if (riderLat == null || riderLng == null) {
            return GeoUtils.distanceKm(
                    delivery.getPickupLatitude(), delivery.getPickupLongitude(),
                    delivery.getDropoffLatitude(), delivery.getDropoffLongitude()
            );
        }
        if (delivery.getStatus() == DeliveryStatus.ASSIGNED
                || delivery.getStatus() == DeliveryStatus.ARRIVED_AT_RESTAURANT) {
            Double toPickup = GeoUtils.distanceKm(
                    riderLat, riderLng, delivery.getPickupLatitude(), delivery.getPickupLongitude()
            );
            Double pickupToDropoff = GeoUtils.distanceKm(
                    delivery.getPickupLatitude(), delivery.getPickupLongitude(),
                    delivery.getDropoffLatitude(), delivery.getDropoffLongitude()
            );
            if (toPickup != null && pickupToDropoff != null) {
                return BigDecimal.valueOf(toPickup + pickupToDropoff)
                        .setScale(2, RoundingMode.HALF_UP)
                        .doubleValue();
            }
            return toPickup != null ? toPickup : pickupToDropoff;
        }
        return GeoUtils.distanceKm(
                riderLat, riderLng, delivery.getDropoffLatitude(), delivery.getDropoffLongitude()
        );
    }

    private RiderResponse toRiderResponse(Rider rider) {
        RiderLocationCache.LiveLocationSnapshot cached = riderLocationCache.getLiveLocation(rider.getId()).orElse(null);
        BigDecimal lat = cached != null ? cached.latitude() : rider.getCurrentLatitude();
        BigDecimal lng = cached != null ? cached.longitude() : rider.getCurrentLongitude();
        Double heading = cached != null ? cached.heading() : rider.getCurrentHeading();
        Double speed = cached != null ? cached.speedKmh() : rider.getCurrentSpeedKmh();
        LocalDateTime lastAt = cached != null ? cached.updatedAt() : rider.getLastLocationAt();

        return new RiderResponse(
                rider.getId(),
                rider.getUserId(),
                rider.getFullName(),
                rider.getPhoneNumber(),
                rider.getVehicleType(),
                rider.getVehiclePlateNumber(),
                rider.getStatus(),
                rider.isVerified(),
                lat,
                lng,
                heading,
                speed,
                lastAt,
                rider.getTotalDeliveries(),
                rider.getCreatedAt()
        );
    }

    private String trimOrNull(String val) {
        return val == null || val.isBlank() ? null : val.trim();
    }
}
