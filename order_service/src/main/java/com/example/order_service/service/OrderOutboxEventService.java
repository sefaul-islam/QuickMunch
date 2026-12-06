package com.example.order_service.service;

import com.example.order_service.dto.DeliveryAddressDTO;
import com.example.order_service.dto.OrderEvent;
import com.example.order_service.dto.OutboxEventCreatedSignal;
import com.example.order_service.entity.DeliveryAddress;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.OutboxEvent;
import com.example.order_service.repository.OutboxEventRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Implements a transactional outbox for order lifecycle domain events.
 * Events are persisted inside the order DB transaction and relayed to RabbitMQ
 * after commit, with scheduled retries providing at-least-once delivery.
 */
@Service
@Slf4j
public class OrderOutboxEventService {

    private static final String AGGREGATE_TYPE_ORDER = "ORDER";

    private final OutboxEventRepository outboxEventRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @Value("${rabbitmq.exchange.order}")
    private String orderExchange;

    @Value("${rabbitmq.routing-key.order-created}")
    private String orderCreatedRoutingKey;

    @Value("${rabbitmq.routing-key.order-status-updated}")
    private String orderStatusUpdatedRoutingKey;

    @Value("${rabbitmq.routing-key.order-cancelled}")
    private String orderCancelledRoutingKey;

    public OrderOutboxEventService(
            OutboxEventRepository outboxEventRepository,
            ApplicationEventPublisher applicationEventPublisher,
            RabbitTemplate rabbitTemplate,
            PlatformTransactionManager transactionManager
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.applicationEventPublisher = applicationEventPublisher;
        this.rabbitTemplate = rabbitTemplate;
        this.requiresNewTxTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueOrderCreated(Order order, String email) {
        enqueue(order, email, orderCreatedRoutingKey, "ORDER_CREATED");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueOrderStatusUpdated(Order order, String email) {
        enqueue(order, email, orderStatusUpdatedRoutingKey, "ORDER_STATUS_UPDATED");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueOrderCancelled(Order order, String email) {
        enqueue(order, email, orderCancelledRoutingKey, "ORDER_CANCELLED");
    }

    private void enqueue(Order order, String email, String routingKey, String eventType) {
        UUID eventId = UUID.randomUUID();
        OrderEvent payloadEvent = buildOrderEvent(order, email, eventType);
        String payloadJson = jsonMapper.writeValueAsString(payloadEvent);

        OutboxEvent outboxEvent = OutboxEvent.builder()
                .id(eventId)
                .aggregateType(AGGREGATE_TYPE_ORDER)
                .aggregateId(order.getId())
                .eventType(eventType)
                .routingKey(routingKey)
                .payload(payloadJson)
                .published(false)
                .publishAttempts(0)
                .build();

        outboxEventRepository.save(outboxEvent);
        applicationEventPublisher.publishEvent(new OutboxEventCreatedSignal(eventId));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOutboxEventCreated(OutboxEventCreatedSignal signal) {
        publishEventById(signal.outboxEventId());
    }

    @Scheduled(fixedDelayString = "${outbox.relay-interval-ms:30000}")
    public void relayPendingEvents() {
        List<OutboxEvent> pending = outboxEventRepository.findTop50ByPublishedFalseOrderByCreatedAtAsc();
        for (OutboxEvent event : pending) {
            publishEventById(event.getId());
        }
    }

    private void publishEventById(UUID outboxEventId) {
        requiresNewTxTemplate.executeWithoutResult(status ->
                outboxEventRepository.findByIdForUpdate(outboxEventId)
                        .ifPresent(this::publishSingleEvent)
        );
    }

    public boolean publishSingleEvent(OutboxEvent outboxEvent) {
        if (outboxEvent.isPublished()) {
            return true;
        }
        try {
            OrderEvent eventPayload = jsonMapper.readValue(outboxEvent.getPayload(), OrderEvent.class);

            rabbitTemplate.convertAndSend(
                    orderExchange,
                    outboxEvent.getRoutingKey(),
                    eventPayload,
                    message -> {
                        message.getMessageProperties().setMessageId(outboxEvent.getId().toString());
                        return message;
                    }
            );

            outboxEvent.setPublished(true);
            outboxEvent.setPublishedAt(LocalDateTime.now());
            outboxEvent.setPublishAttempts(outboxEvent.getPublishAttempts() + 1);
            outboxEvent.setLastError(null);
            outboxEventRepository.save(outboxEvent);
            log.info("Published {} event ({}) for order {}",
                    outboxEvent.getEventType(), outboxEvent.getId(), eventPayload.orderNumber());
            return true;
        } catch (RuntimeException ex) {
            outboxEvent.setPublishAttempts(outboxEvent.getPublishAttempts() + 1);
            outboxEvent.setLastError(truncateError(ex.getMessage()));
            outboxEventRepository.save(outboxEvent);
            log.error("Failed to publish order outbox event {} ({}): {}",
                    outboxEvent.getId(), outboxEvent.getRoutingKey(), ex.getMessage());
            return false;
        }
    }

    private OrderEvent buildOrderEvent(Order order, String email, String eventType) {
        DeliveryAddress address = order.getDeliveryAddress();
        DeliveryAddressDTO deliveryAddressDTO = address == null ? null : new DeliveryAddressDTO(
                address.getLabel(),
                address.getStreet(),
                address.getCity(),
                address.getState(),
                address.getPostalCode(),
                address.getCountry(),
                address.getRecipientName(),
                address.getRecipientPhoneNumber(),
                address.getDeliveryInstructions(),
                address.getLatitude(),
                address.getLongitude()
        );
        return new OrderEvent(
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                order.getRestaurantId(),
                email,
                order.getStatus(),
                order.getTotalAmount(),
                deliveryAddressDTO,
                eventType,
                LocalDateTime.now(),
                order.getPickupAddress(),
                order.getPickupLatitude(),
                order.getPickupLongitude()
        );
    }

    private String truncateError(String message) {
        if (message == null) {
            return "Unknown publishing error";
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }
}
