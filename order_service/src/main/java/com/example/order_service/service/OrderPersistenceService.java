package com.example.order_service.service;

import com.example.order_service.dto.CreateOrderDTO;
import com.example.order_service.dto.DeliveryAddressDTO;
import com.example.order_service.dto.DeliveryEventDTO;
import com.example.order_service.dto.PaymentEventDTO;
import com.example.order_service.entity.DeliveryAddress;
import com.example.order_service.entity.Order;
import com.example.order_service.entity.OrderItem;
import com.example.order_service.entity.ProcessedEvent;
import com.example.order_service.enums.OrderStatus;
import com.example.order_service.enums.PaymentStatus;
import com.example.order_service.exception.EmptyCartException;
import com.example.order_service.exception.InvalidOrderStateException;
import com.example.order_service.exception.OrderNotFoundException;
import com.example.order_service.message.OrderEventPublisher;
import com.example.order_service.repository.CartItemRepository;
import com.example.order_service.repository.CartRepository;
import com.example.order_service.repository.OrderRepository;
import com.example.order_service.repository.ProcessedEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderPersistenceService {

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final OrderEventPublisher orderEventPublisher;

    @Value("${order.delivery-fee:2.99}")
    private BigDecimal defaultDeliveryFee;

    @Transactional
    public Order saveOrderAndClearCart(
            String userId,
            String email,
            Long restaurantId,
            Long cartId,
            CreateOrderDTO dto,
            BigDecimal subtotal,
            List<OrderItem> orderItems
    ) {
        return saveOrderAndClearCart(
                userId,
                email,
                restaurantId,
                cartId,
                dto,
                subtotal,
                orderItems,
                null,
                null,
                null
        );
    }

    @Transactional
    public Order saveOrderAndClearCart(
            String userId,
            String email,
            Long restaurantId,
            Long cartId,
            CreateOrderDTO dto,
            BigDecimal subtotal,
            List<OrderItem> orderItems,
            String pickupAddress,
            BigDecimal pickupLatitude,
            BigDecimal pickupLongitude
    ) {
        cartItemRepository.deleteAllByCartId(cartId);
        int deletedCarts = cartRepository.deleteCartById(cartId);
        if (deletedCarts == 0) {
            throw new EmptyCartException("Cart is empty or has already been checked out");
        }

        Order order = Order.builder()
                .orderNumber("QM-" + UUID.randomUUID()
                        .toString()
                        .replace("-", "")
                        .substring(0, 20)
                )
                .userId(userId)
                .restaurantId(restaurantId)
                .pickupAddress(pickupAddress)
                .pickupLatitude(pickupLatitude)
                .pickupLongitude(pickupLongitude)
                .deliveryAddressId(dto.deliveryAddressId())
                .status(OrderStatus.PENDING)
                .subtotal(subtotal)
                .deliveryFee(defaultDeliveryFee)
                .totalAmount(subtotal.add(defaultDeliveryFee))
                .paymentStatus(PaymentStatus.PENDING)
                .deliveryAddress(mapToDeliveryAddress(dto.deliveryAddress()))
                .build();

        for (OrderItem item : orderItems) {
            item.setOrder(order);
            order.getItems().add(item);
        }

        Order savedOrder = orderRepository.saveAndFlush(order);
        orderEventPublisher.publishOrderCreated(savedOrder, email);
        return savedOrder;
    }

    @Transactional
    public Order updateOrderStatusAndEnqueue(Long orderId, OrderStatus nextStatus, String customerEmail) {
        Order order = orderRepository.findWithItemsByIdForUpdate(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        validateStatusTransition(order.getStatus(), nextStatus);

        order.setStatus(nextStatus);
        Order savedOrder = orderRepository.saveAndFlush(order);

        if (nextStatus == OrderStatus.CANCELLED) {
            orderEventPublisher.publishOrderCancelled(savedOrder, customerEmail);
        } else {
            orderEventPublisher.publishOrderStatusUpdated(savedOrder, customerEmail);
        }
        return savedOrder;
    }

    @Transactional
    public Order cancelOrderByCustomerAndEnqueue(Long orderId, String email, String userId) {
        Order order = orderRepository.findWithItemsByIdForUpdate(orderId)
                .filter(o -> o.getUserId().equals(userId))
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new InvalidOrderStateException("Order cannot be cancelled in status: " + order.getStatus());
        }

        order.setStatus(OrderStatus.CANCELLED);
        Order savedOrder = orderRepository.saveAndFlush(order);
        orderEventPublisher.publishOrderCancelled(savedOrder, email);
        return savedOrder;
    }

    @Transactional
    public boolean applyPaymentCompleted(PaymentEventDTO event) {
        if (event.eventId() != null && processedEventRepository.existsById(event.eventId())) {
            log.info("Skipping duplicate PAYMENT_COMPLETED event {} for order {}", event.eventId(), event.orderId());
            return false;
        }

        Optional<Order> orderOpt = orderRepository.findWithItemsByIdForUpdate(event.orderId());
        if (orderOpt.isEmpty()) {
            log.warn("Order {} not found for PAYMENT_COMPLETED event {}", event.orderId(), event.eventId());
            return false;
        }

        Order order = orderOpt.get();
        if (order.getPaymentStatus() != PaymentStatus.PAID && order.getPaymentStatus() != PaymentStatus.REFUNDED) {
            order.setPaymentStatus(PaymentStatus.PAID);
            orderRepository.saveAndFlush(order);
            if (order.getStatus() == OrderStatus.CANCELLED) {
                log.warn("Order {} ({}) received PAYMENT_COMPLETED while CANCELLED; manual refund may be required",
                        order.getId(), order.getOrderNumber());
            } else {
                log.info("Updated paymentStatus to PAID for order {} ({})", order.getId(), order.getOrderNumber());
            }
        }

        recordProcessedEvent(event.eventId(), "PAYMENT_COMPLETED");
        return true;
    }

    @Transactional
    public boolean applyPaymentFailed(PaymentEventDTO event) {
        if (event.eventId() != null && processedEventRepository.existsById(event.eventId())) {
            log.info("Skipping duplicate PAYMENT_FAILED event {} for order {}", event.eventId(), event.orderId());
            return false;
        }

        Optional<Order> orderOpt = orderRepository.findWithItemsByIdForUpdate(event.orderId());
        if (orderOpt.isEmpty()) {
            log.warn("Order {} not found for PAYMENT_FAILED event {}", event.orderId(), event.eventId());
            return false;
        }

        Order order = orderOpt.get();
        if (order.getPaymentStatus() == PaymentStatus.PENDING) {
            order.setPaymentStatus(PaymentStatus.FAILED);
            orderRepository.saveAndFlush(order);
            log.info("Updated paymentStatus to FAILED for order {} ({})", order.getId(), order.getOrderNumber());
        } else {
            log.info("Preserving paymentStatus {} for order {} on PAYMENT_FAILED event {}",
                    order.getPaymentStatus(), order.getId(), event.eventId());
        }

        recordProcessedEvent(event.eventId(), "PAYMENT_FAILED");
        return true;
    }

    @Transactional
    public boolean applyPaymentCancelled(PaymentEventDTO event) {
        if (event.eventId() != null && processedEventRepository.existsById(event.eventId())) {
            log.info("Skipping duplicate PAYMENT_CANCELLED event {} for order {}", event.eventId(), event.orderId());
            return false;
        }

        Optional<Order> orderOpt = orderRepository.findWithItemsByIdForUpdate(event.orderId());
        if (orderOpt.isEmpty()) {
            log.warn("Order {} not found for PAYMENT_CANCELLED event {}", event.orderId(), event.eventId());
            return false;
        }

        Order order = orderOpt.get();
        log.info("Recorded PAYMENT_CANCELLED for order {} (current paymentStatus={})",
                order.getId(), order.getPaymentStatus());
        recordProcessedEvent(event.eventId(), "PAYMENT_CANCELLED");
        return true;
    }

    @Transactional
    public boolean applyDeliveryPickedUp(DeliveryEventDTO event) {
        if (event.eventId() != null && processedEventRepository.existsById(event.eventId())) {
            log.info("Skipping duplicate DELIVERY_PICKED_UP event {} for order {}", event.eventId(), event.orderId());
            return false;
        }

        Optional<Order> orderOpt = orderRepository.findWithItemsByIdForUpdate(event.orderId());
        if (orderOpt.isEmpty()) {
            log.warn("Order {} not found for DELIVERY_PICKED_UP event {}", event.orderId(), event.eventId());
            return false;
        }

        Order order = orderOpt.get();
        if (order.getStatus() == OrderStatus.READY) {
            order.setStatus(OrderStatus.OUT_FOR_DELIVERY);
            Order saved = orderRepository.saveAndFlush(order);
            orderEventPublisher.publishOrderStatusUpdated(saved, event.customerEmail());
            log.info("Transitioned order {} ({}) to OUT_FOR_DELIVERY on delivery pickup",
                    saved.getId(), saved.getOrderNumber());
        }

        recordProcessedEvent(event.eventId(), "DELIVERY_PICKED_UP");
        return true;
    }

    @Transactional
    public boolean applyDeliveryDelivered(DeliveryEventDTO event) {
        if (event.eventId() != null && processedEventRepository.existsById(event.eventId())) {
            log.info("Skipping duplicate DELIVERY_DELIVERED event {} for order {}", event.eventId(), event.orderId());
            return false;
        }

        Optional<Order> orderOpt = orderRepository.findWithItemsByIdForUpdate(event.orderId());
        if (orderOpt.isEmpty()) {
            log.warn("Order {} not found for DELIVERY_DELIVERED event {}", event.orderId(), event.eventId());
            return false;
        }

        Order order = orderOpt.get();
        if (order.getStatus() == OrderStatus.OUT_FOR_DELIVERY || order.getStatus() == OrderStatus.READY) {
            order.setStatus(OrderStatus.DELIVERED);
            Order saved = orderRepository.saveAndFlush(order);
            orderEventPublisher.publishOrderStatusUpdated(saved, event.customerEmail());
            log.info("Transitioned order {} ({}) to DELIVERED on delivery completion",
                    saved.getId(), saved.getOrderNumber());
        }

        recordProcessedEvent(event.eventId(), "DELIVERY_DELIVERED");
        return true;
    }

    private void recordProcessedEvent(UUID eventId, String eventType) {
        if (eventId != null) {
            processedEventRepository.saveAndFlush(ProcessedEvent.builder()
                    .eventId(eventId)
                    .eventType(eventType)
                    .processedAt(LocalDateTime.now())
                    .build());
        }
    }

    private void validateStatusTransition(OrderStatus current, OrderStatus next) {
        boolean valid = switch (current) {
            case PENDING -> next == OrderStatus.CONFIRMED || next == OrderStatus.CANCELLED;
            case CONFIRMED -> next == OrderStatus.PREPARING || next == OrderStatus.CANCELLED;
            case PREPARING -> next == OrderStatus.READY;
            case READY -> next == OrderStatus.OUT_FOR_DELIVERY;
            case OUT_FOR_DELIVERY -> next == OrderStatus.DELIVERED;
            default -> false;
        };
        if (!valid) {
            throw new InvalidOrderStateException("Invalid status transition from " + current + " to " + next);
        }
    }

    public DeliveryAddress mapToDeliveryAddress(DeliveryAddressDTO deliveryAddressDTO) {
        return DeliveryAddress.builder()
                .label(deliveryAddressDTO.label())
                .street(deliveryAddressDTO.street())
                .city(deliveryAddressDTO.city())
                .state(deliveryAddressDTO.state())
                .postalCode(deliveryAddressDTO.postalCode())
                .country(deliveryAddressDTO.country())
                .latitude(deliveryAddressDTO.latitude())
                .longitude(deliveryAddressDTO.longitude())
                .recipientName(deliveryAddressDTO.recipientName())
                .recipientPhoneNumber(deliveryAddressDTO.recipientPhoneNumber())
                .deliveryInstructions(deliveryAddressDTO.deliveryInstructions())
                .build();
    }
}
