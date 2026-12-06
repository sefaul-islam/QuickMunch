package com.example.order_service.message;

import com.example.order_service.entity.Order;
import com.example.order_service.service.OrderOutboxEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderEventPublisher {

    private final OrderOutboxEventService orderOutboxEventService;

    @Transactional(propagation = Propagation.MANDATORY)
    public void publishOrderCreated(Order order, String email) {
        orderOutboxEventService.enqueueOrderCreated(order, email);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publishOrderStatusUpdated(Order order, String email) {
        orderOutboxEventService.enqueueOrderStatusUpdated(order, email);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publishOrderCancelled(Order order, String email) {
        orderOutboxEventService.enqueueOrderCancelled(order, email);
    }
}
