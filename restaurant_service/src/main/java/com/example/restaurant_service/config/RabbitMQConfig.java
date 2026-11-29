package com.example.restaurant_service.config;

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

    @Value("${rabbitmq.exchange.restaurant}")
    private String restaurantExchange;

    @Value("${rabbitmq.queue.application-submitted}")
    private String applicationSubmittedQueue;

    @Value("${rabbitmq.queue.application-approved}")
    private String applicationApprovedQueue;

    @Value("${rabbitmq.queue.application-rejected}")
    private String applicationRejectedQueue;

    @Value("${rabbitmq.routing-key.application-submitted}")
    private String applicationSubmittedRoutingKey;

    @Value("${rabbitmq.routing-key.application-approved}")
    private String applicationApprovedRoutingKey;

    @Value("${rabbitmq.routing-key.application-rejected}")
    private String applicationRejectedRoutingKey;

    @Bean
    public DirectExchange restaurantExchange() {
        return new DirectExchange(restaurantExchange);
    }

    @Bean
    public Queue applicationSubmittedQueue() {
        return new Queue(applicationSubmittedQueue, true);
    }

    @Bean
    public Queue applicationApprovedQueue() {
        return new Queue(applicationApprovedQueue, true);
    }

    @Bean
    public Queue applicationRejectedQueue() {
        return new Queue(applicationRejectedQueue, true);
    }

    @Bean
    public Binding bindingApplicationSubmitted() {
        return BindingBuilder.bind(applicationSubmittedQueue())
                .to(restaurantExchange())
                .with(applicationSubmittedRoutingKey);
    }

    @Bean
    public Binding bindingApplicationApproved() {
        return BindingBuilder.bind(applicationApprovedQueue())
                .to(restaurantExchange())
                .with(applicationApprovedRoutingKey);
    }

    @Bean
    public Binding bindingApplicationRejected() {
        return BindingBuilder.bind(applicationRejectedQueue())
                .to(restaurantExchange())
                .with(applicationRejectedRoutingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        JsonMapper jsonMapper = JsonMapper.builder()
                .findAndAddModules()
                .build();
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
