package org.example.delivery_service.config;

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
public class RabbitMQConfig {

    @Value("${rabbitmq.exchange.delivery}")
    private String deliveryExchange;

    @Value("${rabbitmq.exchange.order}")
    private String orderExchange;

    @Value("${rabbitmq.queue.delivery-assigned}")
    private String deliveryAssignedQueue;

    @Value("${rabbitmq.queue.delivery-picked-up}")
    private String deliveryPickedUpQueue;

    @Value("${rabbitmq.queue.delivery-delivered}")
    private String deliveryDeliveredQueue;

    @Value("${rabbitmq.queue.delivery-cancelled}")
    private String deliveryCancelledQueue;

    @Value("${rabbitmq.queue.delivery-order-status-updated}")
    private String deliveryOrderStatusUpdatedQueue;

    @Value("${rabbitmq.queue.delivery-order-cancelled}")
    private String deliveryOrderCancelledQueue;

    @Value("${rabbitmq.routing-key.delivery-assigned}")
    private String deliveryAssignedRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-picked-up}")
    private String deliveryPickedUpRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-delivered}")
    private String deliveryDeliveredRoutingKey;

    @Value("${rabbitmq.routing-key.delivery-cancelled}")
    private String deliveryCancelledRoutingKey;

    @Value("${rabbitmq.routing-key.order-status-updated}")
    private String orderStatusUpdatedRoutingKey;

    @Value("${rabbitmq.routing-key.order-cancelled}")
    private String orderCancelledRoutingKey;

    @Bean
    public DirectExchange deliveryExchange() {
        return new DirectExchange(deliveryExchange);
    }

    @Bean
    public DirectExchange orderExchange() {
        return new DirectExchange(orderExchange);
    }

    @Bean
    public Queue deliveryAssignedQueue() {
        return new Queue(deliveryAssignedQueue, true);
    }

    @Bean
    public Queue deliveryPickedUpQueue() {
        return new Queue(deliveryPickedUpQueue, true);
    }

    @Bean
    public Queue deliveryDeliveredQueue() {
        return new Queue(deliveryDeliveredQueue, true);
    }

    @Bean
    public Queue deliveryCancelledQueue() {
        return new Queue(deliveryCancelledQueue, true);
    }

    @Bean
    public Queue deliveryOrderStatusUpdatedQueue() {
        return new Queue(deliveryOrderStatusUpdatedQueue, true);
    }

    @Bean
    public Queue deliveryOrderCancelledQueue() {
        return new Queue(deliveryOrderCancelledQueue, true);
    }

    @Bean
    public Binding bindingDeliveryAssigned() {
        return BindingBuilder.bind(deliveryAssignedQueue()).to(deliveryExchange()).with(deliveryAssignedRoutingKey);
    }

    @Bean
    public Binding bindingDeliveryPickedUp() {
        return BindingBuilder.bind(deliveryPickedUpQueue()).to(deliveryExchange()).with(deliveryPickedUpRoutingKey);
    }

    @Bean
    public Binding bindingDeliveryDelivered() {
        return BindingBuilder.bind(deliveryDeliveredQueue()).to(deliveryExchange()).with(deliveryDeliveredRoutingKey);
    }

    @Bean
    public Binding bindingDeliveryCancelled() {
        return BindingBuilder.bind(deliveryCancelledQueue()).to(deliveryExchange()).with(deliveryCancelledRoutingKey);
    }

    @Bean
    public Binding bindingOrderStatusUpdatedForDelivery() {
        return BindingBuilder.bind(deliveryOrderStatusUpdatedQueue())
                .to(orderExchange())
                .with(orderStatusUpdatedRoutingKey);
    }

    @Bean
    public Binding bindingOrderCancelledForDelivery() {
        return BindingBuilder.bind(deliveryOrderCancelledQueue())
                .to(orderExchange())
                .with(orderCancelledRoutingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        JsonMapper jsonMapper = JsonMapper.builder()
                .findAndAddModules()
                .build();
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
