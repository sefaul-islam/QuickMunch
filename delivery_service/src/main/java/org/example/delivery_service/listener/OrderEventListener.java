package org.example.delivery_service.listener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.delivery_service.event.OrderEventDTO;
import org.example.delivery_service.service.DeliveryService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderEventListener {

    private final DeliveryService deliveryService;

    @RabbitListener(queues = "${rabbitmq.queue.delivery-order-status-updated}")
    public void handleOrderStatusUpdated(OrderEventDTO event, Message message) {
        UUID messageId = extractMessageId(message);
        if (event == null) {
            log.warn("Ignoring null order status event");
            return;
        }
        if ("READY".equalsIgnoreCase(event.status())) {
            log.info("Received READY status for order {} (id={})", event.orderNumber(), event.orderId());
            deliveryService.handleOrderReadyEvent(event, messageId);
        }
    }

    @RabbitListener(queues = "${rabbitmq.queue.delivery-order-cancelled}")
    public void handleOrderCancelled(OrderEventDTO event, Message message) {
        UUID messageId = extractMessageId(message);
        if (event == null) {
            log.warn("Ignoring null order cancelled event");
            return;
        }
        log.info("Received ORDER_CANCELLED for order {} (id={})", event.orderNumber(), event.orderId());
        deliveryService.handleOrderCancelledEvent(event, messageId);
    }

    private UUID extractMessageId(Message message) {
        if (message == null || message.getMessageProperties() == null) {
            return null;
        }
        String raw = message.getMessageProperties().getMessageId();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
