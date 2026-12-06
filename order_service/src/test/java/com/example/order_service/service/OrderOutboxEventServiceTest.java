package com.example.order_service.service;

import com.example.order_service.dto.OrderEvent;
import com.example.order_service.entity.DeliveryAddress;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.OutboxEvent;
import com.example.order_service.enums.OrderStatus;
import com.example.order_service.repository.OutboxEventRepository;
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
class OrderOutboxEventServiceTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private PlatformTransactionManager transactionManager;

    private OrderOutboxEventService outboxEventService;

    @Captor
    private ArgumentCaptor<OutboxEvent> outboxCaptor;

    @Captor
    private ArgumentCaptor<OrderEvent> eventCaptor;

    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        outboxEventService = new OrderOutboxEventService(
                outboxEventRepository, applicationEventPublisher, rabbitTemplate, transactionManager
        );
        ReflectionTestUtils.setField(outboxEventService, "orderExchange", "order.exchange");
        ReflectionTestUtils.setField(outboxEventService, "orderCreatedRoutingKey", "order.created");
        ReflectionTestUtils.setField(outboxEventService, "orderStatusUpdatedRoutingKey", "order.status.updated");
        ReflectionTestUtils.setField(outboxEventService, "orderCancelledRoutingKey", "order.cancelled");
    }

    @Test
    void enqueueOrderCancelled_persistsOutboxRowWithOrderEventPayload() {
        Order order = Order.builder()
                .id(12L)
                .orderNumber("QM-CAN-12")
                .userId("kc-user-1")
                .restaurantId(3L)
                .status(OrderStatus.CANCELLED)
                .totalAmount(new BigDecimal("42.50"))
                .deliveryAddress(DeliveryAddress.builder()
                        .street("12 Main St")
                        .city("Dhaka")
                        .postalCode("1200")
                        .recipientPhoneNumber("01700000000")
                        .build())
                .build();

        outboxEventService.enqueueOrderCancelled(order, "customer@example.com");

        verify(outboxEventRepository).save(outboxCaptor.capture());
        OutboxEvent saved = outboxCaptor.getValue();
        assertEquals("order.cancelled", saved.getRoutingKey());
        assertEquals("ORDER_CANCELLED", saved.getEventType());
        assertEquals(12L, saved.getAggregateId());
        assertFalse(saved.isPublished());

        OrderEvent event = jsonMapper.readValue(saved.getPayload(), OrderEvent.class);
        assertEquals("QM-CAN-12", event.orderNumber());
        assertEquals("customer@example.com", event.email());
        assertEquals(OrderStatus.CANCELLED, event.status());
    }

    @Test
    void relayPendingEvents_retriesAfterRabbitMqFailureAndMarksPublished() {
        UUID eventId = UUID.randomUUID();
        OutboxEvent outbox = OutboxEvent.builder()
                .id(eventId)
                .aggregateType("ORDER")
                .aggregateId(12L)
                .eventType("ORDER_STATUS_UPDATED")
                .routingKey("order.status.updated")
                .payload(jsonMapper.writeValueAsString(new OrderEvent(
                        "QM-12", "kc-user-1", 3L, "customer@example.com",
                        OrderStatus.PREPARING, new BigDecimal("42.50"), null,
                        "ORDER_STATUS_UPDATED", LocalDateTime.now()
                )))
                .published(false)
                .publishAttempts(0)
                .build();

        doThrow(new AmqpConnectException(new RuntimeException("Broker down")))
                .when(rabbitTemplate).convertAndSend(
                        eq("order.exchange"),
                        eq("order.status.updated"),
                        any(OrderEvent.class),
                        any(MessagePostProcessor.class)
                );

        assertFalse(outboxEventService.publishSingleEvent(outbox));
        assertFalse(outbox.isPublished());
        assertEquals(1, outbox.getPublishAttempts());
        assertNotNull(outbox.getLastError());

        doNothing().when(rabbitTemplate).convertAndSend(
                eq("order.exchange"),
                eq("order.status.updated"),
                eventCaptor.capture(),
                any(MessagePostProcessor.class)
        );
        when(outboxEventRepository.findTop50ByPublishedFalseOrderByCreatedAtAsc()).thenReturn(List.of(outbox));
        when(outboxEventRepository.findByIdForUpdate(eventId)).thenReturn(Optional.of(outbox));

        outboxEventService.relayPendingEvents();

        assertTrue(outbox.isPublished());
        assertEquals(2, outbox.getPublishAttempts());
        assertNull(outbox.getLastError());
        assertEquals("QM-12", eventCaptor.getValue().orderNumber());
    }
}
