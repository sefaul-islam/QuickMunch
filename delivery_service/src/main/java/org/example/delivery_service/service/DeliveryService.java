package org.example.delivery_service.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.delivery_service.dto.*;
import org.example.delivery_service.entity.Delivery;
import org.example.delivery_service.entity.DeliveryLocationPoint;
import org.example.delivery_service.entity.ProcessedEvent;
import org.example.delivery_service.entity.Rider;
import org.example.delivery_service.enums.DeliveryStatus;
import org.example.delivery_service.enums.RiderStatus;
import org.example.delivery_service.event.OrderEventDTO;
import org.example.delivery_service.exception.DeliveryNotFoundException;
import org.example.delivery_service.exception.InvalidDeliveryStateException;
import org.example.delivery_service.exception.NoAvailableRiderException;
import org.example.delivery_service.exception.RiderNotFoundException;
import org.example.delivery_service.geo.GeoUtils;
import org.example.delivery_service.geo.RiderLocationCache;
import org.example.delivery_service.repository.DeliveryLocationPointRepository;
import org.example.delivery_service.repository.DeliveryRepository;
import org.example.delivery_service.repository.ProcessedEventRepository;
import org.example.delivery_service.repository.RiderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DeliveryService {

    private final DeliveryRepository deliveryRepository;
    private final RiderRepository riderRepository;
    private final DeliveryLocationPointRepository locationPointRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final RiderLocationCache riderLocationCache;
    private final RiderService riderService;
    private final DeliveryOutboxEventService outboxEventService;
    private final DeliveryTrackingBroadcaster trackingBroadcaster;
    private final GeocodingService geocodingService;
    private final TransactionTemplate transactionTemplate;

    @Value("${delivery.default-pickup-latitude:23.7925}")
    private BigDecimal defaultPickupLat;

    @Value("${delivery.default-pickup-longitude:90.4078}")
    private BigDecimal defaultPickupLng;

    @Value("${delivery.default-dropoff-latitude:23.7465}")
    private BigDecimal defaultDropoffLat;

    @Value("${delivery.default-dropoff-longitude:90.3760}")
    private BigDecimal defaultDropoffLng;

    public DeliveryResponse createDelivery(CreateDeliveryRequest request) {
        Optional<DeliveryResponse> existing = transactionTemplate.execute(status ->
                deliveryRepository.findWithRiderByOrderId(request.orderId()).map(this::toDeliveryResponse));
        if (existing != null && existing.isPresent()) {
            return existing.get();
        }

        // Resolve missing coordinates via Geocoding API strictly outside any DB transaction
        BigDecimal[] pickupCoords = resolveCoordinates(
                request.pickupLatitude(),
                request.pickupLongitude(),
                isGeocodableAddress(request.pickupAddress()) ? request.pickupAddress() : null,
                defaultPickupLat,
                defaultPickupLng
        );
        BigDecimal[] dropoffCoords = resolveCoordinates(
                request.dropoffLatitude(),
                request.dropoffLongitude(),
                buildDropoffGeocodeQuery(request.dropoffAddress(), request.dropoffCity(), request.dropoffPostalCode()),
                defaultDropoffLat,
                defaultDropoffLng
        );

        return transactionTemplate.execute(status ->
                persistDeliveryIfAbsent(request, pickupCoords[0], pickupCoords[1], dropoffCoords[0], dropoffCoords[1]));
    }

    private DeliveryResponse persistDeliveryIfAbsent(
            CreateDeliveryRequest request,
            BigDecimal pickupLat,
            BigDecimal pickupLng,
            BigDecimal dropoffLat,
            BigDecimal dropoffLng
    ) {
        Optional<Delivery> existing = deliveryRepository.findWithRiderByOrderId(request.orderId());
        if (existing.isPresent()) {
            return toDeliveryResponse(existing.get());
        }

        Double distanceKm = GeoUtils.distanceKm(pickupLat, pickupLng, dropoffLat, dropoffLng);
        Integer etaMinutes = GeoUtils.estimateEtaMinutes(distanceKm, null, null);

        Delivery delivery = Delivery.builder()
                .orderId(request.orderId())
                .orderNumber(request.orderNumber())
                .customerId(request.customerId())
                .customerEmail(request.customerEmail())
                .restaurantId(request.restaurantId())
                .status(DeliveryStatus.PENDING_ASSIGNMENT)
                .pickupAddress(request.pickupAddress() != null && !request.pickupAddress().isBlank()
                        ? request.pickupAddress()
                        : "Restaurant #" + request.restaurantId())
                .pickupLatitude(pickupLat)
                .pickupLongitude(pickupLng)
                .dropoffAddress(request.dropoffAddress())
                .dropoffCity(request.dropoffCity())
                .dropoffPostalCode(request.dropoffPostalCode())
                .recipientName(request.recipientName())
                .recipientPhone(request.recipientPhone())
                .deliveryInstructions(request.deliveryInstructions())
                .dropoffLatitude(dropoffLat)
                .dropoffLongitude(dropoffLng)
                .estimatedDistanceKm(distanceKm)
                .estimatedEtaMinutes(etaMinutes)
                .build();

        Delivery saved = deliveryRepository.saveAndFlush(delivery);
        return toDeliveryResponse(saved);
    }

    public void handleOrderReadyEvent(OrderEventDTO event, UUID messageId) {
        if (event == null || !"READY".equalsIgnoreCase(event.status())) {
            return;
        }
        if (event.orderId() == null) {
            log.warn("Ignoring ORDER_READY event for {} because orderId is missing", event.orderNumber());
            return;
        }

        Boolean alreadyHandled = transactionTemplate.execute(status -> {
            if (messageId != null && processedEventRepository.existsById(messageId)) {
                return true;
            }
            if (deliveryRepository.findWithRiderByOrderId(event.orderId()).isPresent()) {
                recordProcessedEvent(messageId, "ORDER_READY");
                return true;
            }
            return false;
        });
        if (Boolean.TRUE.equals(alreadyHandled)) {
            log.info("Skipping duplicate ORDER_READY message {} for order {}", messageId, event.orderNumber());
            return;
        }

        OrderEventDTO.OrderDeliveryAddressDTO addr = event.deliveryAddress();
        String dropoffAddress = addr != null && addr.street() != null
                ? buildFormattedAddress(addr)
                : "Customer Delivery Address";
        String pickupAddress = event.pickupAddress() != null && !event.pickupAddress().isBlank()
                ? event.pickupAddress()
                : "Restaurant #" + event.restaurantId();

        // Geocode missing pickup/dropoff coordinates outside the DB transaction
        BigDecimal[] pickupCoords = resolveCoordinates(
                event.pickupLatitude(),
                event.pickupLongitude(),
                isGeocodableAddress(event.pickupAddress()) ? event.pickupAddress() : null,
                defaultPickupLat,
                defaultPickupLng
        );
        BigDecimal[] dropoffCoords = resolveCoordinates(
                addr != null ? addr.latitude() : null,
                addr != null ? addr.longitude() : null,
                addr != null && addr.street() != null ? dropoffAddress : null,
                defaultDropoffLat,
                defaultDropoffLng
        );

        CreateDeliveryRequest createRequest = new CreateDeliveryRequest(
                event.orderId(),
                event.orderNumber(),
                event.userId(),
                event.email(),
                event.restaurantId(),
                pickupAddress,
                pickupCoords[0],
                pickupCoords[1],
                dropoffAddress,
                addr != null ? addr.city() : null,
                addr != null ? addr.postalCode() : null,
                addr != null ? addr.recipientName() : null,
                addr != null ? addr.recipientPhoneNumber() : null,
                addr != null ? addr.deliveryInstructions() : null,
                dropoffCoords[0],
                dropoffCoords[1]
        );

        transactionTemplate.executeWithoutResult(status -> {
            if (messageId != null && processedEventRepository.existsById(messageId)) {
                return;
            }
            if (deliveryRepository.findWithRiderByOrderId(event.orderId()).isEmpty()) {
                persistDeliveryIfAbsent(createRequest, pickupCoords[0], pickupCoords[1], dropoffCoords[0], dropoffCoords[1]);
            }
            recordProcessedEvent(messageId, "ORDER_READY");
        });

        log.info("Created PENDING_ASSIGNMENT delivery for READY order {} (id={})", event.orderNumber(), event.orderId());
    }

    private BigDecimal[] resolveCoordinates(
            BigDecimal providedLat,
            BigDecimal providedLng,
            String addressToGeocode,
            BigDecimal fallbackLat,
            BigDecimal fallbackLng
    ) {
        if (providedLat != null && providedLng != null) {
            return new BigDecimal[]{providedLat, providedLng};
        }
        if (addressToGeocode != null && !addressToGeocode.isBlank()) {
            Optional<PlaceSuggestionDTO> geocoded = geocodingService.geocodeAddress(addressToGeocode);
            if (geocoded.isPresent()
                    && geocoded.get().latitude() != null
                    && geocoded.get().longitude() != null) {
                return new BigDecimal[]{geocoded.get().latitude(), geocoded.get().longitude()};
            }
        }
        return new BigDecimal[]{
                providedLat != null ? providedLat : fallbackLat,
                providedLng != null ? providedLng : fallbackLng
        };
    }

    private static boolean isGeocodableAddress(String address) {
        if (address == null || address.isBlank()) {
            return false;
        }
        String trimmed = address.trim();
        return !trimmed.startsWith("Restaurant #") && !"Customer Delivery Address".equalsIgnoreCase(trimmed);
    }

    private static String buildDropoffGeocodeQuery(String address, String city, String postalCode) {
        if (!isGeocodableAddress(address)) {
            return null;
        }
        StringBuilder sb = new StringBuilder(address.trim());
        if (city != null && !city.isBlank() && !address.toLowerCase().contains(city.trim().toLowerCase())) {
            sb.append(", ").append(city.trim());
        }
        if (postalCode != null && !postalCode.isBlank() && !address.contains(postalCode.trim())) {
            sb.append(" ").append(postalCode.trim());
        }
        return sb.toString();
    }

    @Transactional
    public void handleOrderCancelledEvent(OrderEventDTO event, UUID messageId) {
        if (event == null) {
            return;
        }
        if (messageId != null && processedEventRepository.existsById(messageId)) {
            log.info("Skipping duplicate ORDER_CANCELLED message {} for order {}", messageId, event.orderNumber());
            return;
        }

        Optional<Delivery> deliveryOpt = event.orderId() != null
                ? deliveryRepository.findWithRiderByOrderIdForUpdate(event.orderId())
                : (event.orderNumber() != null
                        ? deliveryRepository.findWithRiderByOrderNumberForUpdate(event.orderNumber())
                        : Optional.empty());

        if (deliveryOpt.isPresent()) {
            Delivery delivery = deliveryOpt.get();
            if (!delivery.getStatus().isTerminal()) {
                releaseRiderIfAssigned(delivery);
                delivery.setStatus(DeliveryStatus.CANCELLED);
                delivery.setCancelledAt(LocalDateTime.now());
                delivery.setCancellationReason("Order cancelled");
                Delivery saved = deliveryRepository.saveAndFlush(delivery);
                outboxEventService.enqueueDeliveryCancelled(saved, "Order cancelled");
                broadcastStatusUpdate(saved);
                log.info("Cancelled delivery {} due to ORDER_CANCELLED for {}", saved.getId(), saved.getOrderNumber());
            }
        }

        recordProcessedEvent(messageId, "ORDER_CANCELLED");
    }

    @Transactional(readOnly = true)
    public List<DeliveryResponse> getAvailableDeliveries(String riderUserId) {
        Rider rider = riderRepository.findByUserId(riderUserId).orElse(null);
        List<Delivery> available = deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT);

        if (rider != null && rider.getCurrentLatitude() != null && rider.getCurrentLongitude() != null) {
            double rLat = rider.getCurrentLatitude().doubleValue();
            double rLng = rider.getCurrentLongitude().doubleValue();
            available = available.stream()
                    .sorted(Comparator.comparingDouble(d -> {
                        if (d.getPickupLatitude() == null || d.getPickupLongitude() == null) {
                            return Double.MAX_VALUE;
                        }
                        return GeoUtils.distanceKm(rLat, rLng,
                                d.getPickupLatitude().doubleValue(), d.getPickupLongitude().doubleValue());
                    }))
                    .toList();
        }

        return available.stream().map(this::toDeliveryResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<DeliveryResponse> getRiderDeliveries(String riderUserId) {
        Rider rider = riderRepository.findByUserId(riderUserId)
                .orElseThrow(() -> new RiderNotFoundException("Rider profile not registered yet"));
        return deliveryRepository.findByRiderIdOrderByCreatedAtDesc(rider.getId()).stream()
                .map(this::toDeliveryResponse)
                .toList();
    }

    @Transactional
    public DeliveryResponse acceptDelivery(Long deliveryId, String riderUserId) {
        Rider rider = riderRepository.findByUserIdForUpdate(riderUserId)
                .orElseThrow(() -> new RiderNotFoundException("Register your rider profile before accepting deliveries"));
        Delivery delivery = deliveryRepository.findWithRiderByIdForUpdate(deliveryId)
                .orElseThrow(() -> new DeliveryNotFoundException("Delivery not found with id: " + deliveryId));

        return assignRiderInternal(delivery, rider);
    }

    @Transactional
    public DeliveryResponse autoAssignNearestRider(Long deliveryId, double maxRadiusKm) {
        Delivery delivery = deliveryRepository.findWithRiderByIdForUpdate(deliveryId)
                .orElseThrow(() -> new DeliveryNotFoundException("Delivery not found with id: " + deliveryId));

        if (delivery.getStatus() != DeliveryStatus.PENDING_ASSIGNMENT) {
            throw new InvalidDeliveryStateException(
                    "Delivery is already in status " + delivery.getStatus() + " and cannot be auto-assigned"
            );
        }

        BigDecimal lat = delivery.getPickupLatitude() != null ? delivery.getPickupLatitude() : defaultPickupLat;
        BigDecimal lng = delivery.getPickupLongitude() != null ? delivery.getPickupLongitude() : defaultPickupLng;

        List<NearbyRiderResponse> candidates =
                riderService.findNearbyAvailableRiders(lat.doubleValue(), lng.doubleValue(), maxRadiusKm, 10);

        for (NearbyRiderResponse candidate : candidates) {
            Optional<Rider> lockedRider = riderRepository.findByIdForUpdate(candidate.riderId());
            if (lockedRider.isPresent()
                    && lockedRider.get().getStatus() == RiderStatus.AVAILABLE
                    && lockedRider.get().isVerified()) {
                return assignRiderInternal(delivery, lockedRider.get());
            }
        }

        throw new NoAvailableRiderException("No available verified riders found within " + maxRadiusKm + " km");
    }

    @Transactional
    public DeliveryResponse updateDeliveryStatus(
            Long deliveryId,
            UpdateDeliveryStatusRequest request,
            String requesterUserId,
            boolean isAdmin
    ) {
        Delivery delivery = deliveryRepository.findWithRiderByIdForUpdate(deliveryId)
                .orElseThrow(() -> new DeliveryNotFoundException("Delivery not found with id: " + deliveryId));

        if (!isAdmin) {
            if (delivery.getRider() == null || !delivery.getRider().getUserId().equals(requesterUserId)) {
                throw new AccessDeniedException("Only the assigned rider can update this delivery");
            }
        }

        validateDeliveryTransition(delivery.getStatus(), request.status());

        LocalDateTime now = LocalDateTime.now();
        delivery.setStatus(request.status());

        switch (request.status()) {
            case PICKED_UP -> {
                delivery.setPickedUpAt(now);
                recalculateMetricsForRider(delivery, delivery.getRider());
                Delivery saved = deliveryRepository.saveAndFlush(delivery);
                outboxEventService.enqueueDeliveryPickedUp(saved);
                broadcastStatusUpdate(saved);
                return toDeliveryResponse(saved);
            }
            case DELIVERED -> {
                delivery.setDeliveredAt(now);
                delivery.setEstimatedDistanceKm(0.0);
                delivery.setEstimatedEtaMinutes(0);
                if (delivery.getRider() != null) {
                    Rider rider = riderRepository.findByIdForUpdate(delivery.getRider().getId())
                            .orElse(delivery.getRider());
                    rider.setTotalDeliveries(rider.getTotalDeliveries() + 1);
                    rider.setStatus(RiderStatus.AVAILABLE);
                    riderRepository.saveAndFlush(rider);
                    readdRiderToAvailableGeoIfLocated(rider);
                }
                Delivery saved = deliveryRepository.saveAndFlush(delivery);
                outboxEventService.enqueueDeliveryDelivered(saved);
                broadcastStatusUpdate(saved);
                return toDeliveryResponse(saved);
            }
            case CANCELLED -> {
                delivery.setCancelledAt(now);
                delivery.setCancellationReason(request.reason() != null && !request.reason().isBlank()
                        ? request.reason().trim()
                        : "Delivery cancelled");
                releaseRiderIfAssigned(delivery);
                Delivery saved = deliveryRepository.saveAndFlush(delivery);
                outboxEventService.enqueueDeliveryCancelled(saved, saved.getCancellationReason());
                broadcastStatusUpdate(saved);
                return toDeliveryResponse(saved);
            }
            default -> {
                recalculateMetricsForRider(delivery, delivery.getRider());
                Delivery saved = deliveryRepository.saveAndFlush(delivery);
                broadcastStatusUpdate(saved);
                return toDeliveryResponse(saved);
            }
        }
    }

    @Transactional(readOnly = true)
    public DeliveryResponse getDeliveryByOrderId(Long orderId, String requesterUserId, boolean isPrivileged) {
        Delivery delivery = deliveryRepository.findWithRiderByOrderId(orderId)
                .orElseThrow(() -> new DeliveryNotFoundException("No delivery found for order " + orderId));
        verifyTrackingAccess(delivery, requesterUserId, isPrivileged);
        return toDeliveryResponse(delivery);
    }

    @Transactional(readOnly = true)
    public DeliveryTrackingResponse getTrackingByDeliveryId(
            Long deliveryId,
            String requesterUserId,
            boolean isPrivileged
    ) {
        Delivery delivery = deliveryRepository.findWithRiderById(deliveryId)
                .orElseThrow(() -> new DeliveryNotFoundException("Delivery not found with id: " + deliveryId));
        verifyTrackingAccess(delivery, requesterUserId, isPrivileged);
        return buildTrackingResponse(delivery);
    }

    @Transactional(readOnly = true)
    public DeliveryTrackingResponse getTrackingByOrderId(
            Long orderId,
            String requesterUserId,
            boolean isPrivileged
    ) {
        Delivery delivery = deliveryRepository.findWithRiderByOrderId(orderId)
                .orElseThrow(() -> new DeliveryNotFoundException("No delivery found for order " + orderId));
        verifyTrackingAccess(delivery, requesterUserId, isPrivileged);
        return buildTrackingResponse(delivery);
    }

    public SseEmitter streamTrackingByDeliveryId(Long deliveryId, String requesterUserId, boolean isPrivileged) {
        DeliveryTrackingResponse snapshot = getTrackingByDeliveryId(deliveryId, requesterUserId, isPrivileged);
        return trackingBroadcaster.subscribe(snapshot.deliveryId(), snapshot);
    }

    public SseEmitter streamTrackingByOrderId(Long orderId, String requesterUserId, boolean isPrivileged) {
        DeliveryTrackingResponse snapshot = getTrackingByOrderId(orderId, requesterUserId, isPrivileged);
        return trackingBroadcaster.subscribe(snapshot.deliveryId(), snapshot);
    }

    private DeliveryResponse assignRiderInternal(Delivery delivery, Rider rider) {
        if (delivery.getStatus() != DeliveryStatus.PENDING_ASSIGNMENT) {
            throw new InvalidDeliveryStateException(
                    "Delivery " + delivery.getId() + " is not available for assignment (status: " + delivery.getStatus() + ")"
            );
        }
        if (!rider.isVerified()) {
            throw new InvalidDeliveryStateException("Rider account is not verified");
        }
        if (rider.getStatus() != RiderStatus.AVAILABLE) {
            throw new InvalidDeliveryStateException(
                    "Rider must be AVAILABLE to accept a delivery (current status: " + rider.getStatus() + ")"
            );
        }

        rider.setStatus(RiderStatus.ON_DELIVERY);
        riderRepository.saveAndFlush(rider);
        riderLocationCache.markRiderUnavailableForDispatch(rider.getId());

        delivery.setRider(rider);
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setAssignedAt(LocalDateTime.now());
        recalculateMetricsForRider(delivery, rider);

        Delivery saved = deliveryRepository.saveAndFlush(delivery);
        outboxEventService.enqueueDeliveryAssigned(saved);
        broadcastStatusUpdate(saved);
        return toDeliveryResponse(saved);
    }

    private void recalculateMetricsForRider(Delivery delivery, Rider rider) {
        if (rider == null) {
            return;
        }
        Double distanceKm = riderService.computeRemainingDistanceKm(
                delivery, rider.getCurrentLatitude(), rider.getCurrentLongitude()
        );
        Integer eta = GeoUtils.estimateEtaMinutes(distanceKm, rider.getVehicleType(), rider.getCurrentSpeedKmh());
        delivery.setEstimatedDistanceKm(distanceKm);
        delivery.setEstimatedEtaMinutes(eta);
    }

    private void releaseRiderIfAssigned(Delivery delivery) {
        if (delivery.getRider() != null) {
            Rider rider = riderRepository.findByIdForUpdate(delivery.getRider().getId())
                    .orElse(delivery.getRider());
            if (rider.getStatus() == RiderStatus.ON_DELIVERY) {
                rider.setStatus(RiderStatus.AVAILABLE);
                riderRepository.saveAndFlush(rider);
                readdRiderToAvailableGeoIfLocated(rider);
            }
        }
    }

    private void readdRiderToAvailableGeoIfLocated(Rider rider) {
        if (rider.getCurrentLatitude() != null && rider.getCurrentLongitude() != null) {
            riderLocationCache.updateRiderLocation(new RiderLocationCache.LiveLocationSnapshot(
                    rider.getId(),
                    rider.getCurrentLatitude(),
                    rider.getCurrentLongitude(),
                    rider.getCurrentHeading(),
                    rider.getCurrentSpeedKmh(),
                    null,
                    rider.getLastLocationAt() != null ? rider.getLastLocationAt() : LocalDateTime.now()
            ), true);
        }
    }

    private void validateDeliveryTransition(DeliveryStatus current, DeliveryStatus next) {
        boolean valid = switch (current) {
            case PENDING_ASSIGNMENT -> next == DeliveryStatus.CANCELLED;
            case ASSIGNED -> next == DeliveryStatus.ARRIVED_AT_RESTAURANT
                    || next == DeliveryStatus.PICKED_UP
                    || next == DeliveryStatus.CANCELLED;
            case ARRIVED_AT_RESTAURANT -> next == DeliveryStatus.PICKED_UP
                    || next == DeliveryStatus.CANCELLED;
            case PICKED_UP -> next == DeliveryStatus.IN_TRANSIT || next == DeliveryStatus.DELIVERED;
            case IN_TRANSIT -> next == DeliveryStatus.DELIVERED;
            default -> false;
        };
        if (!valid) {
            throw new InvalidDeliveryStateException(
                    "Invalid delivery status transition from " + current + " to " + next
            );
        }
    }

    private void verifyTrackingAccess(Delivery delivery, String requesterUserId, boolean isPrivileged) {
        if (isPrivileged) {
            return;
        }
        boolean isCustomer = delivery.getCustomerId().equals(requesterUserId);
        boolean isAssignedRider = delivery.getRider() != null
                && delivery.getRider().getUserId().equals(requesterUserId);
        if (!isCustomer && !isAssignedRider) {
            throw new AccessDeniedException("You do not have permission to track this delivery");
        }
    }

    private DeliveryTrackingResponse buildTrackingResponse(Delivery delivery) {
        Rider rider = delivery.getRider();
        LocationPointDTO livePoint = null;

        if (rider != null) {
            RiderLocationCache.LiveLocationSnapshot cached =
                    riderLocationCache.getLiveLocation(rider.getId()).orElse(null);
            if (cached != null) {
                livePoint = new LocationPointDTO(
                        cached.latitude(),
                        cached.longitude(),
                        cached.heading(),
                        cached.speedKmh(),
                        cached.accuracyMeters(),
                        cached.updatedAt()
                );
            } else if (rider.getCurrentLatitude() != null && rider.getCurrentLongitude() != null) {
                livePoint = new LocationPointDTO(
                        rider.getCurrentLatitude(),
                        rider.getCurrentLongitude(),
                        rider.getCurrentHeading(),
                        rider.getCurrentSpeedKmh(),
                        null,
                        rider.getLastLocationAt()
                );
            }
        }

        List<LocationPointDTO> history = locationPointRepository
                .findTop200ByDeliveryIdOrderByRecordedAtAsc(delivery.getId())
                .stream()
                .map(p -> new LocationPointDTO(
                        p.getLatitude(),
                        p.getLongitude(),
                        p.getHeading(),
                        p.getSpeedKmh(),
                        p.getAccuracyMeters(),
                        p.getRecordedAt()
                ))
                .toList();

        return new DeliveryTrackingResponse(
                delivery.getId(),
                delivery.getOrderId(),
                delivery.getOrderNumber(),
                delivery.getStatus(),
                rider != null ? rider.getId() : null,
                rider != null ? rider.getFullName() : null,
                rider != null ? rider.getPhoneNumber() : null,
                rider != null ? rider.getVehicleType() : null,
                rider != null ? rider.getVehiclePlateNumber() : null,
                delivery.getPickupAddress(),
                delivery.getPickupLatitude(),
                delivery.getPickupLongitude(),
                delivery.getDropoffAddress(),
                delivery.getDropoffLatitude(),
                delivery.getDropoffLongitude(),
                livePoint,
                delivery.getEstimatedDistanceKm(),
                delivery.getEstimatedEtaMinutes(),
                history,
                delivery.getUpdatedAt()
        );
    }

    private void broadcastStatusUpdate(Delivery delivery) {
        Rider rider = delivery.getRider();
        trackingBroadcaster.broadcastUpdate(new LiveTrackingUpdate(
                "STATUS_UPDATED",
                delivery.getId(),
                delivery.getOrderId(),
                delivery.getOrderNumber(),
                delivery.getStatus(),
                rider != null ? rider.getId() : null,
                rider != null ? rider.getCurrentLatitude() : null,
                rider != null ? rider.getCurrentLongitude() : null,
                rider != null ? rider.getCurrentHeading() : null,
                rider != null ? rider.getCurrentSpeedKmh() : null,
                null,
                delivery.getEstimatedDistanceKm(),
                delivery.getEstimatedEtaMinutes(),
                LocalDateTime.now()
        ));
    }

    private void recordProcessedEvent(UUID eventId, String eventType) {
        if (eventId != null) {
            processedEventRepository.saveAndFlush(ProcessedEvent.builder()
                    .eventId(eventId)
                    .eventType(eventType)
                    .processedAt(LocalDateTime.now())
                    .build());
        }
    }

    private String buildFormattedAddress(OrderEventDTO.OrderDeliveryAddressDTO addr) {
        StringBuilder sb = new StringBuilder(addr.street());
        if (addr.city() != null && !addr.city().isBlank()) {
            sb.append(", ").append(addr.city());
        }
        if (addr.postalCode() != null && !addr.postalCode().isBlank()) {
            sb.append(" ").append(addr.postalCode());
        }
        return sb.toString();
    }

    private DeliveryResponse toDeliveryResponse(Delivery delivery) {
        Rider rider = delivery.getRider();
        return new DeliveryResponse(
                delivery.getId(),
                delivery.getOrderId(),
                delivery.getOrderNumber(),
                delivery.getCustomerId(),
                delivery.getRestaurantId(),
                delivery.getStatus(),
                rider != null ? rider.getId() : null,
                rider != null ? rider.getFullName() : null,
                rider != null ? rider.getPhoneNumber() : null,
                rider != null ? rider.getVehicleType() : null,
                rider != null ? rider.getVehiclePlateNumber() : null,
                delivery.getPickupAddress(),
                delivery.getPickupLatitude(),
                delivery.getPickupLongitude(),
                delivery.getDropoffAddress(),
                delivery.getDropoffCity(),
                delivery.getDropoffPostalCode(),
                delivery.getRecipientName(),
                delivery.getRecipientPhone(),
                delivery.getDeliveryInstructions(),
                delivery.getDropoffLatitude(),
                delivery.getDropoffLongitude(),
                delivery.getEstimatedDistanceKm(),
                delivery.getEstimatedEtaMinutes(),
                delivery.getAssignedAt(),
                delivery.getPickedUpAt(),
                delivery.getDeliveredAt(),
                delivery.getCancelledAt(),
                delivery.getCancellationReason(),
                delivery.getCreatedAt(),
                delivery.getUpdatedAt()
        );
    }
}
