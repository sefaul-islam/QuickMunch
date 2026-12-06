package org.example.delivery_service.service;

import org.example.delivery_service.dto.*;
import org.example.delivery_service.entity.OutboxEvent;
import org.example.delivery_service.enums.DeliveryStatus;
import org.example.delivery_service.enums.RiderStatus;
import org.example.delivery_service.enums.VehicleType;
import org.example.delivery_service.event.DeliveryEvent;
import org.example.delivery_service.event.OrderEventDTO;
import org.example.delivery_service.exception.InvalidDeliveryStateException;
import org.example.delivery_service.geo.InMemoryRiderLocationCache;
import org.example.delivery_service.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
class DeliveryLifecycleIntegrationTest {

    @Autowired
    private RiderService riderService;

    @Autowired
    private DeliveryService deliveryService;

    @Autowired
    private DeliveryTrackingBroadcaster trackingBroadcaster;

    @Autowired
    private InMemoryRiderLocationCache locationCache;

    @Autowired
    private DeliveryLocationPointRepository locationPointRepository;

    @Autowired
    private DeliveryRepository deliveryRepository;

    @Autowired
    private RiderRepository riderRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void cleanState() {
        locationPointRepository.deleteAll();
        outboxEventRepository.deleteAll();
        processedEventRepository.deleteAll();
        deliveryRepository.deleteAll();
        riderRepository.deleteAll();
        locationCache.clear();
        reset(rabbitTemplate);
    }

    @Test
    void fullDeliveryAndRealTimeGpsTrackingFlow() {
        // 1. Register two riders, bring them AVAILABLE, send GPS locations (rider-near is closer to pickup)
        riderService.upsertRiderProfile("kc-rider-far", new UpsertRiderProfileRequest(
                "Far Rider", "01711111111", VehicleType.BICYCLE, "BIKE-01"
        ));
        riderService.updateShiftStatus("kc-rider-far", RiderStatus.AVAILABLE);
        riderService.updateLocation("kc-rider-far", new UpdateRiderLocationRequest(
                new BigDecimal("23.7200000"), new BigDecimal("90.3500000"), null, 14.0, 10.0
        ));

        RiderResponse nearRider = riderService.upsertRiderProfile("kc-rider-near", new UpsertRiderProfileRequest(
                "Near Rider", "01722222222", VehicleType.MOTORBIKE, "DHAKA-99"
        ));
        riderService.updateShiftStatus("kc-rider-near", RiderStatus.AVAILABLE);
        riderService.updateLocation("kc-rider-near", new UpdateRiderLocationRequest(
                new BigDecimal("23.7910000"), new BigDecimal("90.4060000"), 45.0, 25.0, 5.0
        ));

        // 2. Receive ORDER_STATUS_UPDATED (READY) from order_service -> creates PENDING_ASSIGNMENT delivery idempotently
        UUID msgId = UUID.randomUUID();
        OrderEventDTO readyEvent = new OrderEventDTO(
                301L, "QM-301", "kc-customer-1", 10L, "cust@example.com", "READY",
                new BigDecimal("350.00"),
                new OrderEventDTO.OrderDeliveryAddressDTO(
                        "Home", "Road 27", "Dhaka", "Dhaka", "1209", "BD",
                        "Sefaul", "01700000000", "Call at gate",
                        new BigDecimal("23.7465000"), new BigDecimal("90.3760000")
                ),
                "ORDER_STATUS_UPDATED",
                LocalDateTime.now()
        );
        deliveryService.handleOrderReadyEvent(readyEvent, msgId);
        // Duplicate RabbitMQ delivery ignored
        deliveryService.handleOrderReadyEvent(readyEvent, msgId);
        assertEquals(1, deliveryRepository.count());

        DeliveryResponse created = deliveryService.getDeliveryByOrderId(301L, "kc-customer-1", false);
        assertEquals(DeliveryStatus.PENDING_ASSIGNMENT, created.status());

        // 3. Auto-assign selects the nearest available rider (kc-rider-near) and writes outbox event
        DeliveryResponse assigned = deliveryService.autoAssignNearestRider(created.id(), 15.0);
        assertEquals(DeliveryStatus.ASSIGNED, assigned.status());
        assertEquals(nearRider.id(), assigned.riderId());
        assertEquals(RiderStatus.ON_DELIVERY, riderService.getMyProfile("kc-rider-near").status());

        // Rider cannot go offline while ON_DELIVERY
        assertThrows(InvalidDeliveryStateException.class,
                () -> riderService.updateShiftStatus("kc-rider-near", RiderStatus.OFFLINE));

        // 4. Customer opens SSE tracking stream (unauthorized customer rejected)
        assertThrows(AccessDeniedException.class,
                () -> deliveryService.getTrackingByOrderId(301L, "kc-stranger", false));
        SseEmitter emitter = deliveryService.streamTrackingByOrderId(301L, "kc-customer-1", false);
        assertNotNull(emitter);
        assertEquals(1, trackingBroadcaster.subscriberCount(created.id()));

        // 5. Rider confirms pickup -> emits delivery.picked_up via outbox
        DeliveryResponse pickedUp = deliveryService.updateDeliveryStatus(
                created.id(), new UpdateDeliveryStatusRequest(DeliveryStatus.PICKED_UP, null), "kc-rider-near", false
        );
        assertEquals(DeliveryStatus.PICKED_UP, pickedUp.status());
        assertNotNull(pickedUp.pickedUpAt());

        // 6. Rider sends 2 live GPS pings en route -> persisted in history, updates ETA/distance, pushes SSE
        riderService.updateLocation("kc-rider-near", new UpdateRiderLocationRequest(
                new BigDecimal("23.7700000"), new BigDecimal("90.3900000"), null, 28.0, 6.0
        ));
        riderService.updateLocation("kc-rider-near", new UpdateRiderLocationRequest(
                new BigDecimal("23.7550000"), new BigDecimal("90.3810000"), null, 26.0, 5.0
        ));

        DeliveryTrackingResponse tracking = deliveryService.getTrackingByOrderId(301L, "kc-customer-1", false);
        assertEquals(2, tracking.routeHistory().size());
        assertNotNull(tracking.currentRiderLocation());
        assertEquals(new BigDecimal("23.7550000"), tracking.currentRiderLocation().latitude());
        assertNotNull(tracking.currentRiderLocation().heading());
        assertNotNull(tracking.remainingDistanceKm());
        assertTrue(tracking.remainingDistanceKm() > 0);
        assertNotNull(tracking.estimatedEtaMinutes());

        // 7. Rider marks DELIVERED -> emits delivery.delivered, increments totalDeliveries, frees rider to AVAILABLE
        DeliveryResponse delivered = deliveryService.updateDeliveryStatus(
                created.id(), new UpdateDeliveryStatusRequest(DeliveryStatus.DELIVERED, null), "kc-rider-near", false
        );
        assertEquals(DeliveryStatus.DELIVERED, delivered.status());
        assertEquals(0.0, delivered.estimatedDistanceKm());
        assertEquals(0, delivered.estimatedEtaMinutes());

        RiderResponse riderAfter = riderService.getMyProfile("kc-rider-near");
        assertEquals(RiderStatus.AVAILABLE, riderAfter.status());
        assertEquals(1, riderAfter.totalDeliveries());

        // Outbox emitted 3 events: delivery.assigned, delivery.picked_up, delivery.delivered
        List<OutboxEvent> outbox = outboxEventRepository.findAll();
        assertEquals(3, outbox.size());
        assertTrue(outbox.stream().allMatch(OutboxEvent::isPublished));
        verify(rabbitTemplate, times(3)).convertAndSend(
                eq("delivery.exchange"),
                anyString(),
                any(DeliveryEvent.class),
                any(MessagePostProcessor.class)
        );
    }

    @Test
    void orderCancelledEvent_cancelsAssignedDeliveryAndFreesRider() {
        riderService.upsertRiderProfile("kc-rider-1", new UpsertRiderProfileRequest(
                "Rider One", "01733333333", VehicleType.SCOOTER, null
        ));
        riderService.updateShiftStatus("kc-rider-1", RiderStatus.AVAILABLE);

        DeliveryResponse created = deliveryService.createDelivery(new CreateDeliveryRequest(
                401L, "QM-401", "kc-cust-401", "cust401@example.com", 5L,
                "Kitchen A", new BigDecimal("23.79"), new BigDecimal("90.40"),
                "Road 10", "Dhaka", "1200", "Alice", "01700000000", null,
                new BigDecimal("23.75"), new BigDecimal("90.38")
        ));
        deliveryService.acceptDelivery(created.id(), "kc-rider-1");
        assertEquals(RiderStatus.ON_DELIVERY, riderService.getMyProfile("kc-rider-1").status());

        OrderEventDTO cancelledEvent = new OrderEventDTO(
                401L, "QM-401", "kc-cust-401", 5L, "cust401@example.com", "CANCELLED",
                new BigDecimal("100.00"), null, "ORDER_CANCELLED", LocalDateTime.now()
        );
        deliveryService.handleOrderCancelledEvent(cancelledEvent, UUID.randomUUID());

        DeliveryResponse after = deliveryService.getDeliveryByOrderId(401L, "kc-cust-401", false);
        assertEquals(DeliveryStatus.CANCELLED, after.status());
        assertEquals(RiderStatus.AVAILABLE, riderService.getMyProfile("kc-rider-1").status());
    }

    @Test
    void orderReadyEvent_usesRealPickupAndDropoffCoordinatesWhenProvided() {
        OrderEventDTO readyEvent = new OrderEventDTO(
                501L,
                "QM-501",
                "kc-cust-501",
                22L,
                "cust501@example.com",
                "READY",
                new BigDecimal("420.00"),
                new OrderEventDTO.OrderDeliveryAddressDTO(
                        "Office",
                        "Road 27, Dhanmondi",
                        "Dhaka",
                        "DH",
                        "1209",
                        "Bangladesh",
                        "Nadia",
                        "01755555555",
                        "Reception desk",
                        new BigDecimal("23.7512345"),
                        new BigDecimal("90.3712345")
                ),
                "ORDER_STATUS_UPDATED",
                LocalDateTime.now(),
                "14 Road 71, Gulshan 2, Dhaka",
                new BigDecimal("23.7945678"),
                new BigDecimal("90.4145678")
        );

        deliveryService.handleOrderReadyEvent(readyEvent, UUID.randomUUID());

        DeliveryResponse created = deliveryService.getDeliveryByOrderId(501L, "kc-cust-501", false);
        assertEquals("14 Road 71, Gulshan 2, Dhaka", created.pickupAddress());
        assertEquals(0, new BigDecimal("23.7945678").compareTo(created.pickupLatitude()));
        assertEquals(0, new BigDecimal("90.4145678").compareTo(created.pickupLongitude()));
        assertEquals(0, new BigDecimal("23.7512345").compareTo(created.dropoffLatitude()));
        assertEquals(0, new BigDecimal("90.3712345").compareTo(created.dropoffLongitude()));
        assertTrue(created.estimatedDistanceKm() > 0);
    }
}
