package com.example.order_service.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class RabbitMQConfiguration {

    @Value("${rabbitmq.exchange.order}")
    private String orderExchange;

    @Value("${rabbitmq.exchange.payment}")
    private String paymentExchange;

    @Value("${rabbitmq.exchange.delivery}")
    private String deliveryExchange;

    @Value("${rabbitmq.queue.order-created}")
    private String orderCreatedQueue;

    @Value("${rabbitmq.queue.order-status-updated}")
    private String orderStatusUpdatedQueue;

    @Value("${rabbitmq.queue.order-cancelled}")
    private String orderCancelledQueue;

    @Value("${rabbitmq.queue.order-payment-completed}")
    private String orderPaymentCompletedQueue;

    @Value("${rabbitmq.queue.order-payment-failed}")
    private String orderPaymentFailedQueue;

    @Value("${rabbitmq.queue.order-payment-cancelled}")
    private String orderPaymentCancelledQueue;

    @Value("${rabbitmq.queue.order-delivery-picked-up}")
    private String orderDeliveryPickedUpQueue;

    @Value("${rabbitmq.queue.order-delivery-delivered}")
    private String orderDeliveryDeliveredQueue;

    @Value("${rabbitmq.routing-key.order-created}")
    private String orderCreatedRoutingKey;

    @Value("${rabbitmq.routing-key.order-status-updated}")
    private String orderStatusUpdatedRoutingKey;

    @Value("${rabbitmq.routing-key.order-cancelled}")
    private String orderCancelledRoutingKey;

    @Value("${rabbitmq.routing-key.payment-completed}")
    private String paymentCompletedRoutingKey;

    @Value("${rabbitmq.routing-key.payment-failed}")
    private String paymentFailedRoutingKey;

    @Value("${rabbitmq.routing-key.payment-cancelled}")
    private String paymentCancelledRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-picked-up}")
    private String deliveryPickedUpRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-delivered}")
    private String deliveryDeliveredRoutingKey;

    @Bean
    public DirectExchange orderExchange() {
        return new DirectExchange(orderExchange);
    }

    @Bean
    public DirectExchange paymentExchange() {
        return new DirectExchange(paymentExchange);
    }

    @Bean
    public DirectExchange deliveryExchange() {
        return new DirectExchange(deliveryExchange);
    }

    @Bean
    public Queue orderCreatedQueue() {
        return new Queue(orderCreatedQueue, true);
    }

    @Bean
    public Queue orderStatusUpdatedQueue() {
        return new Queue(orderStatusUpdatedQueue, true);
    }

    @Bean
    public Queue orderCancelledQueue() {
        return new Queue(orderCancelledQueue, true);
    }

    @Bean
    public Queue orderPaymentCompletedQueue() {
        return new Queue(orderPaymentCompletedQueue, true);
    }

    @Bean
    public Queue orderPaymentFailedQueue() {
        return new Queue(orderPaymentFailedQueue, true);
    }

    @Bean
    public Queue orderPaymentCancelledQueue() {
        return new Queue(orderPaymentCancelledQueue, true);
    }

    @Bean
    public Queue orderDeliveryPickedUpQueue() {
        return new Queue(orderDeliveryPickedUpQueue, true);
    }

    @Bean
    public Queue orderDeliveryDeliveredQueue() {
        return new Queue(orderDeliveryDeliveredQueue, true);
    }

    @Bean
    public Binding bindingOrderCreated() {
        return BindingBuilder.bind(orderCreatedQueue()).to(orderExchange()).with(orderCreatedRoutingKey);
    }

    @Bean
    public Binding bindingOrderStatusUpdated() {
        return BindingBuilder.bind(orderStatusUpdatedQueue()).to(orderExchange()).with(orderStatusUpdatedRoutingKey);
    }

    @Bean
    public Binding bindingOrderCancelled() {
        return BindingBuilder.bind(orderCancelledQueue()).to(orderExchange()).with(orderCancelledRoutingKey);
    }

    @Bean
    public Binding bindingOrderPaymentCompleted() {
        return BindingBuilder.bind(orderPaymentCompletedQueue()).to(paymentExchange()).with(paymentCompletedRoutingKey);
    }

    @Bean
    public Binding bindingOrderPaymentFailed() {
        return BindingBuilder.bind(orderPaymentFailedQueue()).to(paymentExchange()).with(paymentFailedRoutingKey);
    }

    @Bean
    public Binding bindingOrderPaymentCancelled() {
        return BindingBuilder.bind(orderPaymentCancelledQueue()).to(paymentExchange()).with(paymentCancelledRoutingKey);
    }

    @Bean
    public Binding bindingOrderDeliveryPickedUp() {
        return BindingBuilder.bind(orderDeliveryPickedUpQueue()).to(deliveryExchange()).with(deliveryPickedUpRoutingKey);
    }

    @Bean
    public Binding bindingOrderDeliveryDelivered() {
        return BindingBuilder.bind(orderDeliveryDeliveredQueue()).to(deliveryExchange()).with(deliveryDeliveredRoutingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        JsonMapper jsonMapper = JsonMapper.builder()
                .findAndAddModules()
                .build();
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
