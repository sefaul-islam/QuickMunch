package com.example.order_service.message;

import com.example.order_service.dto.PaymentEventDTO;
import com.example.order_service.service.OrderPersistenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventListener {

    private final OrderPersistenceService orderPersistenceService;

    @RabbitListener(queues = "${rabbitmq.queue.order-payment-completed}")
    public void handlePaymentCompleted(PaymentEventDTO event) {
        if (event == null || event.orderId() == null) {
            log.warn("Ignoring malformed PAYMENT_COMPLETED event: {}", event);
            return;
        }
        log.info("Received PAYMENT_COMPLETED event {} for order {}", event.eventId(), event.orderId());
        orderPersistenceService.applyPaymentCompleted(event);
    }

    @RabbitListener(queues = "${rabbitmq.queue.order-payment-failed}")
    public void handlePaymentFailed(PaymentEventDTO event) {
        if (event == null || event.orderId() == null) {
            log.warn("Ignoring malformed PAYMENT_FAILED event: {}", event);
            return;
        }
        log.info("Received PAYMENT_FAILED event {} for order {}", event.eventId(), event.orderId());
        orderPersistenceService.applyPaymentFailed(event);
    }

    @RabbitListener(queues = "${rabbitmq.queue.order-payment-cancelled}")
    public void handlePaymentCancelled(PaymentEventDTO event) {
        if (event == null || event.orderId() == null) {
            log.warn("Ignoring malformed PAYMENT_CANCELLED event: {}", event);
            return;
        }
        log.info("Received PAYMENT_CANCELLED event {} for order {}", event.eventId(), event.orderId());
        orderPersistenceService.applyPaymentCancelled(event);
    }
}
