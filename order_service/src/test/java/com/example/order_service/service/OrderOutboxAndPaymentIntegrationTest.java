package com.example.order_service.service;

import com.example.order_service.dto.DeliveryEventDTO;
import com.example.order_service.dto.OrderEvent;
import com.example.order_service.dto.PaymentEventDTO;
import com.example.order_service.entity.DeliveryAddress;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.OutboxEvent;
import com.example.order_service.enums.OrderStatus;
import com.example.order_service.enums.PaymentStatus;
import com.example.order_service.message.DeliveryEventListener;
import com.example.order_service.message.PaymentEventListener;
import com.example.order_service.repository.OrderRepository;
import com.example.order_service.repository.OutboxEventRepository;
import com.example.order_service.repository.ProcessedEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
class OrderOutboxAndPaymentIntegrationTest {

    @Autowired
    private OrderPersistenceService orderPersistenceService;

    @Autowired
    private OrderOutboxEventService orderOutboxEventService;

    @Autowired
    private PaymentEventListener paymentEventListener;

    @Autowired
    private DeliveryEventListener deliveryEventListener;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void cleanDb() {
        outboxEventRepository.deleteAll();
        processedEventRepository.deleteAll();
        orderRepository.deleteAll();
        reset(rabbitTemplate);
    }

    private Order persistSampleOrder(String orderNumber) {
        return orderRepository.saveAndFlush(Order.builder()
                .orderNumber(orderNumber)
                .userId("kc-cust-1")
                .restaurantId(10L)
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .subtotal(new BigDecimal("20.00"))
                .deliveryFee(new BigDecimal("2.99"))
                .totalAmount(new BigDecimal("22.99"))
                .deliveryAddress(DeliveryAddress.builder()
                        .street("123 Main St")
                        .city("Dhaka")
                        .postalCode("1200")
                        .recipientPhoneNumber("01700000000")
                        .build())
                .build());
    }

    @Test
    void paymentCompletedEvent_updatesOrderPaymentStatusIdempotentlyAndBlocksDowngrade() {
        Order order = persistSampleOrder("QM-PAY-100");
        UUID completedEventId = UUID.randomUUID();
        PaymentEventDTO completedEvent = new PaymentEventDTO(
                completedEventId, 1L, order.getId(), order.getOrderNumber(), "kc-cust-1",
                "cust@example.com", "QMP100", new BigDecimal("22.99"), "BDT",
                "PAID", "PAYMENT_COMPLETED", null, LocalDateTime.now()
        );

        // 1. First delivery updates paymentStatus to PAID
        paymentEventListener.handlePaymentCompleted(completedEvent);

        Order updated = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(PaymentStatus.PAID, updated.getPaymentStatus());
        assertEquals(OrderStatus.PENDING, updated.getStatus());
        assertTrue(processedEventRepository.existsById(completedEventId));

        // 2. Duplicate delivery is ignored idempotently
        paymentEventListener.handlePaymentCompleted(completedEvent);
        assertEquals(1, processedEventRepository.count());

        // 3. Late PAYMENT_FAILED cannot downgrade PAID
        UUID failedEventId = UUID.randomUUID();
        PaymentEventDTO lateFailed = new PaymentEventDTO(
                failedEventId, 2L, order.getId(), order.getOrderNumber(), "kc-cust-1",
                "cust@example.com", "QMP101", new BigDecimal("22.99"), "BDT",
                "FAILED", "PAYMENT_FAILED", "Late timeout", LocalDateTime.now()
        );
        paymentEventListener.handlePaymentFailed(lateFailed);

        Order stillPaid = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(PaymentStatus.PAID, stillPaid.getPaymentStatus());
    }

    @Test
    void paymentFailedEvent_marksPendingOrderFailed() {
        Order order = persistSampleOrder("QM-PAY-200");
        PaymentEventDTO failedEvent = new PaymentEventDTO(
                UUID.randomUUID(), 5L, order.getId(), order.getOrderNumber(), "kc-cust-1",
                "cust@example.com", "QMP200", new BigDecimal("22.99"), "BDT",
                "FAILED", "PAYMENT_FAILED", "Insufficient funds", LocalDateTime.now()
        );

        paymentEventListener.handlePaymentFailed(failedEvent);

        Order updated = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(PaymentStatus.FAILED, updated.getPaymentStatus());
    }

    @Test
    void cancelOrder_writesOutboxAtomicallyAndRelaysAfterBrokerRecovery() {
        Order order = persistSampleOrder("QM-CAN-300");

        // Simulate broker outage on AFTER_COMMIT
        doThrow(new AmqpConnectException(new RuntimeException("RabbitMQ down")))
                .when(rabbitTemplate).convertAndSend(
                        eq("order.exchange"),
                        eq("order.cancelled"),
                        any(OrderEvent.class),
                        any(MessagePostProcessor.class)
                );

        Order cancelled = orderPersistenceService.cancelOrderByCustomerAndEnqueue(
                order.getId(), "cust@example.com", "kc-cust-1"
        );
        assertEquals(OrderStatus.CANCELLED, cancelled.getStatus());

        List<OutboxEvent> outbox = outboxEventRepository.findAll();
        assertEquals(1, outbox.size());
        assertEquals("order.cancelled", outbox.get(0).getRoutingKey());
        assertFalse(outbox.get(0).isPublished());
        assertEquals(1, outbox.get(0).getPublishAttempts());

        // Broker recovers -> scheduled relay delivers event
        reset(rabbitTemplate);
        orderOutboxEventService.relayPendingEvents();

        OutboxEvent relayed = outboxEventRepository.findById(outbox.get(0).getId()).orElseThrow();
        assertTrue(relayed.isPublished());
        assertEquals(2, relayed.getPublishAttempts());
        verify(rabbitTemplate, times(1)).convertAndSend(
                eq("order.exchange"),
                eq("order.cancelled"),
                any(OrderEvent.class),
                any(MessagePostProcessor.class)
        );
    }

    @Test
    void deliveryEvents_transitionReadyOrderToOutForDeliveryAndDeliveredIdempotently() {
        Order order = persistSampleOrder("QM-DEL-400");
        order.setStatus(OrderStatus.READY);
        orderRepository.saveAndFlush(order);

        UUID pickedUpEventId = UUID.randomUUID();
        DeliveryEventDTO pickedUp = new DeliveryEventDTO(
                pickedUpEventId, 10L, order.getId(), order.getOrderNumber(), "kc-cust-1",
                "cust@example.com", 10L, 1L, "Rider One", "01700000000",
                "PICKED_UP", "DELIVERY_PICKED_UP", null, LocalDateTime.now()
        );
        deliveryEventListener.handleDeliveryPickedUp(pickedUp);
        deliveryEventListener.handleDeliveryPickedUp(pickedUp);

        Order afterPickup = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(OrderStatus.OUT_FOR_DELIVERY, afterPickup.getStatus());

        UUID deliveredEventId = UUID.randomUUID();
        DeliveryEventDTO delivered = new DeliveryEventDTO(
                deliveredEventId, 10L, order.getId(), order.getOrderNumber(), "kc-cust-1",
                "cust@example.com", 10L, 1L, "Rider One", "01700000000",
                "DELIVERED", "DELIVERY_DELIVERED", null, LocalDateTime.now()
        );
        deliveryEventListener.handleDeliveryDelivered(delivered);

        Order afterDelivery = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(OrderStatus.DELIVERED, afterDelivery.getStatus());
        assertEquals(2, outboxEventRepository.count());
    }
}
