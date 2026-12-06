package org.example.delivery_service.service;

import lombok.extern.slf4j.Slf4j;
import org.example.delivery_service.entity.Delivery;
import org.example.delivery_service.entity.OutboxEvent;
import org.example.delivery_service.entity.Rider;
import org.example.delivery_service.event.DeliveryEvent;
import org.example.delivery_service.event.OutboxEventCreatedSignal;
import org.example.delivery_service.repository.OutboxEventRepository;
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

@Service
@Slf4j
public class DeliveryOutboxEventService {

    private static final String AGGREGATE_TYPE_DELIVERY = "DELIVERY";

    private final OutboxEventRepository outboxEventRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @Value("${rabbitmq.exchange.delivery}")
    private String deliveryExchange;

    @Value("${rabbitmq.routing-key.delivery-assigned}")
    private String assignedRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-picked-up}")
    private String pickedUpRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-delivered}")
    private String deliveredRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-cancelled}")
    private String cancelledRoutingKey;

    public DeliveryOutboxEventService(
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
    public void enqueueDeliveryAssigned(Delivery delivery) {
        enqueue(delivery, assignedRoutingKey, "DELIVERY_ASSIGNED", null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueDeliveryPickedUp(Delivery delivery) {
        enqueue(delivery, pickedUpRoutingKey, "DELIVERY_PICKED_UP", null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueDeliveryDelivered(Delivery delivery) {
        enqueue(delivery, deliveredRoutingKey, "DELIVERY_DELIVERED", null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueDeliveryCancelled(Delivery delivery, String reason) {
        enqueue(delivery, cancelledRoutingKey, "DELIVERY_CANCELLED", reason);
    }

    private void enqueue(Delivery delivery, String routingKey, String eventType, String reason) {
        UUID eventId = UUID.randomUUID();
        Rider rider = delivery.getRider();
        DeliveryEvent payloadEvent = new DeliveryEvent(
                eventId,
                delivery.getId(),
                delivery.getOrderId(),
                delivery.getOrderNumber(),
                delivery.getCustomerId(),
                delivery.getCustomerEmail(),
                delivery.getRestaurantId(),
                rider != null ? rider.getId() : null,
                rider != null ? rider.getFullName() : null,
                rider != null ? rider.getPhoneNumber() : null,
                delivery.getStatus(),
                eventType,
                reason,
                LocalDateTime.now()
        );

        String payloadJson = jsonMapper.writeValueAsString(payloadEvent);
        OutboxEvent outboxEvent = OutboxEvent.builder()
                .id(eventId)
                .aggregateType(AGGREGATE_TYPE_DELIVERY)
                .aggregateId(delivery.getId())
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
            DeliveryEvent payload = jsonMapper.readValue(outboxEvent.getPayload(), DeliveryEvent.class);

            rabbitTemplate.convertAndSend(
                    deliveryExchange,
                    outboxEvent.getRoutingKey(),
                    payload,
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
            log.info("Published delivery event {} ({}) for order {}",
                    outboxEvent.getEventType(), outboxEvent.getId(), payload.orderNumber());
            return true;
        } catch (RuntimeException ex) {
            outboxEvent.setPublishAttempts(outboxEvent.getPublishAttempts() + 1);
            outboxEvent.setLastError(truncateError(ex.getMessage()));
            outboxEventRepository.save(outboxEvent);
            log.error("Failed to publish delivery outbox event {} ({}): {}",
                    outboxEvent.getId(), outboxEvent.getRoutingKey(), ex.getMessage());
            return false;
        }
    }

    private String truncateError(String message) {
        if (message == null) {
            return "Unknown publishing error";
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }
}
