package com.example.restaurant_service.service;

import com.example.restaurant_service.entity.OutboxEvent;
import com.example.restaurant_service.entity.RestaurantApplication;
import com.example.restaurant_service.event.OutboxEventCreatedSignal;
import com.example.restaurant_service.event.RestaurantApplicationEvent;
import com.example.restaurant_service.repository.OutboxEventRepository;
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
 * Implements a transactional outbox for restaurant application domain events.
 * Events are persisted inside the business transaction and published to RabbitMQ only
 * after commit, with scheduled relay retries providing at-least-once delivery guarantees.
 */
@Service
@Slf4j
public class OutboxEventService {

    private static final String AGGREGATE_TYPE_APPLICATION = "RESTAURANT_APPLICATION";

    private final OutboxEventRepository outboxEventRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @Value("${rabbitmq.exchange.restaurant}")
    private String restaurantExchange;

    @Value("${rabbitmq.routing-key.application-submitted}")
    private String submittedRoutingKey;

    @Value("${rabbitmq.routing-key.application-approved}")
    private String approvedRoutingKey;

    @Value("${rabbitmq.routing-key.application-rejected}")
    private String rejectedRoutingKey;

    public OutboxEventService(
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
    public void enqueueApplicationSubmitted(RestaurantApplication application) {
        enqueue(application, submittedRoutingKey, "RESTAURANT_APPLICATION_SUBMITTED");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueApplicationApproved(RestaurantApplication application) {
        enqueue(application, approvedRoutingKey, "RESTAURANT_APPLICATION_APPROVED");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueApplicationRejected(RestaurantApplication application) {
        enqueue(application, rejectedRoutingKey, "RESTAURANT_APPLICATION_REJECTED");
    }

    private void enqueue(RestaurantApplication application, String routingKey, String eventType) {
        UUID eventId = UUID.randomUUID();
        RestaurantApplicationEvent payloadEvent = new RestaurantApplicationEvent(
                eventId,
                application.getId(),
                application.getApplicantId(),
                application.getRestaurantId(),
                application.getStatus(),
                eventType,
                LocalDateTime.now()
        );

        String payloadJson = jsonMapper.writeValueAsString(payloadEvent);

        OutboxEvent outboxEvent = OutboxEvent.builder()
                .id(eventId)
                .aggregateType(AGGREGATE_TYPE_APPLICATION)
                .aggregateId(application.getId())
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
        requiresNewTxTemplate.executeWithoutResult(status ->
                outboxEventRepository.findById(signal.outboxEventId())
                        .ifPresent(this::publishSingleEvent)
        );
    }

    @Scheduled(fixedDelayString = "${outbox.relay-interval-ms:30000}")
    public void relayPendingEvents() {
        List<OutboxEvent> pending = outboxEventRepository.findTop50ByPublishedFalseOrderByCreatedAtAsc();
        for (OutboxEvent event : pending) {
            requiresNewTxTemplate.executeWithoutResult(status -> publishSingleEvent(event));
        }
    }

    public boolean publishSingleEvent(OutboxEvent outboxEvent) {
        if (outboxEvent.isPublished()) {
            return true;
        }
        try {
            RestaurantApplicationEvent eventPayload =
                    jsonMapper.readValue(outboxEvent.getPayload(), RestaurantApplicationEvent.class);

            rabbitTemplate.convertAndSend(
                    restaurantExchange,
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
            log.info("Published domain event {} ({}) for application {}",
                    outboxEvent.getEventType(), outboxEvent.getId(), outboxEvent.getAggregateId());
            return true;
        } catch (RuntimeException ex) {
            outboxEvent.setPublishAttempts(outboxEvent.getPublishAttempts() + 1);
            outboxEvent.setLastError(truncateError(ex.getMessage()));
            outboxEventRepository.save(outboxEvent);
            log.error("Failed to publish outbox event {} ({}): {}",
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
