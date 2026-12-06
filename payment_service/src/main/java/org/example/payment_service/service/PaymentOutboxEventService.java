package org.example.payment_service.service;

import lombok.extern.slf4j.Slf4j;
import org.example.payment_service.entity.OutboxEvent;
import org.example.payment_service.entity.PaymentTransaction;
import org.example.payment_service.event.OutboxEventCreatedSignal;
import org.example.payment_service.event.PaymentEvent;
import org.example.payment_service.repository.OutboxEventRepository;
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
 * Implements a transactional outbox for payment domain events.
 * Events are persisted inside the payment state transition transaction and published
 * to RabbitMQ only after commit, with scheduled relay retries providing at-least-once delivery.
 */
@Service
@Slf4j
public class PaymentOutboxEventService {

    private static final String AGGREGATE_TYPE_PAYMENT = "PAYMENT_TRANSACTION";

    private final OutboxEventRepository outboxEventRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();

    @Value("${rabbitmq.exchange.payment}")
    private String paymentExchange;

    @Value("${rabbitmq.routing-key.payment-completed}")
    private String completedRoutingKey;

    @Value("${rabbitmq.routing-key.payment-failed}")
    private String failedRoutingKey;

    @Value("${rabbitmq.routing-key.payment-cancelled}")
    private String cancelledRoutingKey;

    public PaymentOutboxEventService(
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
    public void enqueuePaymentCompleted(PaymentTransaction payment) {
        enqueue(payment, completedRoutingKey, "PAYMENT_COMPLETED");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePaymentFailed(PaymentTransaction payment) {
        enqueue(payment, failedRoutingKey, "PAYMENT_FAILED");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePaymentCancelled(PaymentTransaction payment) {
        enqueue(payment, cancelledRoutingKey, "PAYMENT_CANCELLED");
    }

    private void enqueue(PaymentTransaction payment, String routingKey, String eventType) {
        UUID eventId = UUID.randomUUID();
        PaymentEvent payloadEvent = new PaymentEvent(
                eventId,
                payment.getId(),
                payment.getOrderId(),
                payment.getOrderNumber(),
                payment.getUserId(),
                payment.getCustomerEmail(),
                payment.getTranId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                eventType,
                payment.getFailureReason(),
                LocalDateTime.now()
        );

        String payloadJson = jsonMapper.writeValueAsString(payloadEvent);

        OutboxEvent outboxEvent = OutboxEvent.builder()
                .id(eventId)
                .aggregateType(AGGREGATE_TYPE_PAYMENT)
                .aggregateId(payment.getId())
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
            PaymentEvent eventPayload = jsonMapper.readValue(outboxEvent.getPayload(), PaymentEvent.class);

            rabbitTemplate.convertAndSend(
                    paymentExchange,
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
            log.info("Published payment domain event {} ({}) for payment {} (order {})",
                    outboxEvent.getEventType(), outboxEvent.getId(), outboxEvent.getAggregateId(), eventPayload.orderId());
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
