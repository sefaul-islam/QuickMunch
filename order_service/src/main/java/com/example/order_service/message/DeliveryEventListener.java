package com.example.order_service.message;

import com.example.order_service.dto.DeliveryEventDTO;
import com.example.order_service.service.OrderPersistenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DeliveryEventListener {

    private final OrderPersistenceService orderPersistenceService;

    @RabbitListener(queues = "${rabbitmq.queue.order-delivery-picked-up}")
    public void handleDeliveryPickedUp(DeliveryEventDTO event) {
        if (event == null || event.orderId() == null) {
            log.warn("Ignoring malformed DELIVERY_PICKED_UP event: {}", event);
            return;
        }
        log.info("Received DELIVERY_PICKED_UP event {} for order {}", event.eventId(), event.orderId());
        orderPersistenceService.applyDeliveryPickedUp(event);
    }

    @RabbitListener(queues = "${rabbitmq.queue.order-delivery-delivered}")
    public void handleDeliveryDelivered(DeliveryEventDTO event) {
        if (event == null || event.orderId() == null) {
            log.warn("Ignoring malformed DELIVERY_DELIVERED event: {}", event);
            return;
        }
        log.info("Received DELIVERY_DELIVERED event {} for order {}", event.eventId(), event.orderId());
        orderPersistenceService.applyDeliveryDelivered(event);
    }
}
