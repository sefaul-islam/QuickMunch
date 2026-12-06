package com.example.notification_service.listener;

import com.example.notification_service.dto.PaymentEvent;
import com.example.notification_service.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventListener {

    private final NotificationService notificationService;

    @RabbitListener(queues = "${rabbitmq.queue.payment-completed}")
    public void handlePaymentCompleted(PaymentEvent event) {
        if (event == null) {
            log.warn("Ignoring null PAYMENT_COMPLETED event");
            return;
        }
        log.info("Received PAYMENT_COMPLETED event {} for order {}", event.eventId(), event.orderNumber());
        notificationService.processPaymentCompleted(event);
    }

    @RabbitListener(queues = "${rabbitmq.queue.payment-failed}")
    public void handlePaymentFailed(PaymentEvent event) {
        if (event == null) {
            log.warn("Ignoring null PAYMENT_FAILED event");
            return;
        }
        log.info("Received PAYMENT_FAILED event {} for order {}", event.eventId(), event.orderNumber());
        notificationService.processPaymentFailed(event);
    }
}
