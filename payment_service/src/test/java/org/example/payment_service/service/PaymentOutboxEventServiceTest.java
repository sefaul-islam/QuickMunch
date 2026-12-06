package org.example.payment_service.service;

import org.example.payment_service.entity.OutboxEvent;
import org.example.payment_service.entity.PaymentTransaction;
import org.example.payment_service.enums.PaymentStatus;
import org.example.payment_service.event.PaymentEvent;
import org.example.payment_service.repository.OutboxEventRepository;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentOutboxEventServiceTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private PlatformTransactionManager transactionManager;

    private PaymentOutboxEventService outboxEventService;

    @Captor
    private ArgumentCaptor<OutboxEvent> outboxCaptor;

    @Captor
    private ArgumentCaptor<PaymentEvent> eventCaptor;

    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        outboxEventService = new PaymentOutboxEventService(
                outboxEventRepository, applicationEventPublisher, rabbitTemplate, transactionManager
        );
        ReflectionTestUtils.setField(outboxEventService, "paymentExchange", "payment.exchange");
        ReflectionTestUtils.setField(outboxEventService, "completedRoutingKey", "payment.completed");
        ReflectionTestUtils.setField(outboxEventService, "failedRoutingKey", "payment.failed");
        ReflectionTestUtils.setField(outboxEventService, "cancelledRoutingKey", "payment.cancelled");
    }

    @Test
    void enqueuePaymentCompleted_savesOutboxWithRequiredPayloadFields() {
        PaymentTransaction payment = PaymentTransaction.builder()
                .id(42L)
                .orderId(99L)
                .orderNumber("QM-ORD-99")
                .userId("kc-user-99")
                .customerEmail("cust99@example.com")
                .tranId("QMPTRAN99")
                .amount(new BigDecimal("350.00"))
                .currency("BDT")
                .status(PaymentStatus.PAID)
                .build();

        outboxEventService.enqueuePaymentCompleted(payment);

        verify(outboxEventRepository).save(outboxCaptor.capture());
        OutboxEvent saved = outboxCaptor.getValue();
        assertEquals("payment.completed", saved.getRoutingKey());
        assertEquals("PAYMENT_COMPLETED", saved.getEventType());
        assertEquals("PAYMENT_TRANSACTION", saved.getAggregateType());
        assertEquals(42L, saved.getAggregateId());
        assertFalse(saved.isPublished());

        PaymentEvent payload = jsonMapper.readValue(saved.getPayload(), PaymentEvent.class);
        assertEquals(saved.getId(), payload.eventId());
        assertEquals(42L, payload.paymentId());
        assertEquals(99L, payload.orderId());
        assertEquals("QM-ORD-99", payload.orderNumber());
        assertEquals("kc-user-99", payload.userId());
        assertEquals("cust99@example.com", payload.customerEmail());
        assertEquals("QMPTRAN99", payload.tranId());
        assertEquals(new BigDecimal("350.00"), payload.amount());
        assertEquals("BDT", payload.currency());
        assertEquals(PaymentStatus.PAID, payload.status());
        assertNotNull(payload.occurredAt());
    }

    @Test
    void publishSingleEvent_handlesRabbitMqFailureAndSucceedsOnRelayRetry() {
        UUID eventId = UUID.randomUUID();
        OutboxEvent outbox = OutboxEvent.builder()
                .id(eventId)
                .aggregateType("PAYMENT_TRANSACTION")
                .aggregateId(42L)
                .eventType("PAYMENT_COMPLETED")
                .routingKey("payment.completed")
                .payload(jsonMapper.writeValueAsString(new PaymentEvent(
                        eventId, 42L, 99L, "QM-ORD-99", "kc-user-99", "cust99@example.com", "QMPTRAN99",
                        new BigDecimal("350.00"), "BDT", PaymentStatus.PAID,
                        "PAYMENT_COMPLETED", null, LocalDateTime.now()
                )))
                .published(false)
                .publishAttempts(0)
                .build();

        doThrow(new AmqpConnectException(new RuntimeException("Broker unreachable")))
                .when(rabbitTemplate).convertAndSend(
                        eq("payment.exchange"),
                        eq("payment.completed"),
                        any(PaymentEvent.class),
                        any(MessagePostProcessor.class)
                );

        boolean firstResult = outboxEventService.publishSingleEvent(outbox);
        assertFalse(firstResult);
        assertFalse(outbox.isPublished());
        assertEquals(1, outbox.getPublishAttempts());
        assertNotNull(outbox.getLastError());

        // Broker recovers -> scheduled relay retries and succeeds
        doNothing().when(rabbitTemplate).convertAndSend(
                eq("payment.exchange"),
                eq("payment.completed"),
                eventCaptor.capture(),
                any(MessagePostProcessor.class)
        );
        when(outboxEventRepository.findTop50ByPublishedFalseOrderByCreatedAtAsc()).thenReturn(List.of(outbox));
        when(outboxEventRepository.findByIdForUpdate(eventId)).thenReturn(Optional.of(outbox));

        outboxEventService.relayPendingEvents();

        assertTrue(outbox.isPublished());
        assertEquals(2, outbox.getPublishAttempts());
        assertNull(outbox.getLastError());
        assertNotNull(outbox.getPublishedAt());
        assertEquals(eventId, eventCaptor.getValue().eventId());
    }
}
