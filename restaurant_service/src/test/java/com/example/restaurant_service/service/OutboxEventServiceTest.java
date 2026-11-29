package com.example.restaurant_service.service;

import com.example.restaurant_service.entity.OutboxEvent;
import com.example.restaurant_service.entity.RestaurantApplication;
import com.example.restaurant_service.enums.ApplicationStatus;
import com.example.restaurant_service.event.RestaurantApplicationEvent;
import com.example.restaurant_service.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxEventServiceTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private PlatformTransactionManager transactionManager;

    private OutboxEventService outboxEventService;

    @Captor
    private ArgumentCaptor<OutboxEvent> outboxCaptor;

    @Captor
    private ArgumentCaptor<RestaurantApplicationEvent> eventCaptor;

    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        outboxEventService = new OutboxEventService(
                outboxEventRepository, applicationEventPublisher, rabbitTemplate, transactionManager);
        ReflectionTestUtils.setField(outboxEventService, "restaurantExchange", "restaurant.exchange");
        ReflectionTestUtils.setField(outboxEventService, "submittedRoutingKey", "restaurant.application.submitted");
        ReflectionTestUtils.setField(outboxEventService, "approvedRoutingKey", "restaurant.application.approved");
        ReflectionTestUtils.setField(outboxEventService, "rejectedRoutingKey", "restaurant.application.rejected");
    }

    @Test
    void enqueueApplicationApproved_savesOutboxWithRequiredPayloadFields() throws Exception {
        RestaurantApplication app = RestaurantApplication.builder()
                .id(15L)
                .applicantId("kc-app-1")
                .restaurantId(77L)
                .status(ApplicationStatus.APPROVED)
                .build();

        outboxEventService.enqueueApplicationApproved(app);

        verify(outboxEventRepository).save(outboxCaptor.capture());
        OutboxEvent saved = outboxCaptor.getValue();
        assertEquals("restaurant.application.approved", saved.getRoutingKey());
        assertEquals("RESTAURANT_APPLICATION_APPROVED", saved.getEventType());
        assertFalse(saved.isPublished());

        RestaurantApplicationEvent payload =
                jsonMapper.readValue(saved.getPayload(), RestaurantApplicationEvent.class);
        assertEquals(saved.getId(), payload.eventId());
        assertEquals(15L, payload.applicationId());
        assertEquals("kc-app-1", payload.applicantId());
        assertEquals(77L, payload.restaurantId());
        assertEquals(ApplicationStatus.APPROVED, payload.status());
        assertNotNull(payload.occurredAt());
    }

    @Test
    void publishSingleEvent_handlesRabbitMqFailureAndSucceedsOnRetry() throws Exception {
        UUID eventId = UUID.randomUUID();
        OutboxEvent outbox = OutboxEvent.builder()
                .id(eventId)
                .aggregateType("RESTAURANT_APPLICATION")
                .aggregateId(15L)
                .eventType("RESTAURANT_APPLICATION_SUBMITTED")
                .routingKey("restaurant.application.submitted")
                .payload(jsonMapper.writeValueAsString(new RestaurantApplicationEvent(
                        eventId, 15L, "kc-app-1", null, ApplicationStatus.PENDING,
                        "RESTAURANT_APPLICATION_SUBMITTED", LocalDateTime.now()
                )))
                .published(false)
                .publishAttempts(0)
                .build();

        doThrow(new AmqpConnectException(new RuntimeException("Broker down")))
                .when(rabbitTemplate).convertAndSend(
                        eq("restaurant.exchange"),
                        eq("restaurant.application.submitted"),
                        any(RestaurantApplicationEvent.class),
                        any(MessagePostProcessor.class)
                );

        boolean firstResult = outboxEventService.publishSingleEvent(outbox);
        assertFalse(firstResult);
        assertFalse(outbox.isPublished());
        assertEquals(1, outbox.getPublishAttempts());
        assertNotNull(outbox.getLastError());

        // Broker recovers -> scheduled relay succeeds
        doNothing().when(rabbitTemplate).convertAndSend(
                eq("restaurant.exchange"),
                eq("restaurant.application.submitted"),
                eventCaptor.capture(),
                any(MessagePostProcessor.class)
        );
        when(outboxEventRepository.findTop50ByPublishedFalseOrderByCreatedAtAsc())
                .thenReturn(List.of(outbox));

        outboxEventService.relayPendingEvents();

        assertTrue(outbox.isPublished());
        assertEquals(2, outbox.getPublishAttempts());
        assertNull(outbox.getLastError());
        assertNotNull(outbox.getPublishedAt());
        assertEquals(eventId, eventCaptor.getValue().eventId());
    }
}
