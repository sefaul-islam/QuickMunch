package org.example.payment_service.service;

import org.example.payment_service.client.OrderServiceClient;
import org.example.payment_service.client.SslCommerzClient;
import org.example.payment_service.dto.*;
import org.example.payment_service.entity.OutboxEvent;
import org.example.payment_service.entity.PaymentTransaction;
import org.example.payment_service.enums.PaymentStatus;
import org.example.payment_service.event.PaymentEvent;
import org.example.payment_service.exception.IdempotencyConflictException;
import org.example.payment_service.exception.PaymentAlreadyCompletedException;
import org.example.payment_service.repository.OutboxEventRepository;
import org.example.payment_service.repository.PaymentTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
class PaymentIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentOutboxEventService outboxEventService;

    @Autowired
    private PaymentTransactionRepository paymentTransactionRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @MockitoBean
    private OrderServiceClient orderServiceClient;

    @MockitoBean
    private SslCommerzClient sslCommerzClient;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void cleanDb() {
        outboxEventRepository.deleteAll();
        paymentTransactionRepository.deleteAll();
        reset(orderServiceClient, sslCommerzClient, rabbitTemplate);
    }

    private Jwt customerJwt(String subject) {
        return new Jwt(
                "user-bearer-token",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", subject, "email", "customer@example.com", "preferred_username", "customer1")
        );
    }

    @Test
    void initiateAndCompletePayment_enforcesIdempotencyAndTransactionalOutbox() {
        Jwt jwt = customerJwt("kc-cust-1");
        OrderSummaryDTO order = new OrderSummaryDTO(
                501L, "QM-501", "kc-cust-1", 12L, "PENDING", "PENDING", new BigDecimal("725.00")
        );
        when(orderServiceClient.getOrderForUser(501L, "user-bearer-token")).thenReturn(order);
        when(sslCommerzClient.initiateSession(any())).thenReturn(new SslCommerzSessionResponse(
                "SUCCESS", null, "session-501", "https://sandbox.sslcommerz.com/EasyCheckOut/session-501"
        ));

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                501L, null, "Sefaul", "01700000000", "Dhanmondi", "Dhaka", "Bangladesh"
        );

        // 1. First initiation creates a new PENDING transaction
        PaymentInitiationResponse first = paymentService.initiatePayment(req, "idem-order-501", jwt);
        assertFalse(first.idempotentReplay());
        assertEquals(PaymentStatus.PENDING, first.status());
        assertNotNull(first.tranId());
        assertTrue(first.tranId().length() <= 30);

        // 2. Duplicate initiation with same Idempotency-Key replays without calling SSLCommerz again
        PaymentInitiationResponse replay = paymentService.initiatePayment(req, "idem-order-501", jwt);
        assertTrue(replay.idempotentReplay());
        assertEquals(first.tranId(), replay.tranId());
        assertEquals(first.gatewayPageUrl(), replay.gatewayPageUrl());
        verify(sslCommerzClient, times(1)).initiateSession(any());
        assertEquals(1, paymentTransactionRepository.count());

        // 3. Reusing the same Idempotency-Key for a different order throws 409 conflict
        OrderSummaryDTO otherOrder = new OrderSummaryDTO(
                502L, "QM-502", "kc-cust-1", 12L, "PENDING", "PENDING", new BigDecimal("200.00")
        );
        when(orderServiceClient.getOrderForUser(502L, "user-bearer-token")).thenReturn(otherOrder);
        assertThrows(IdempotencyConflictException.class, () -> paymentService.initiatePayment(
                new InitiatePaymentRequest(502L, null, null, null, null, null, null),
                "idem-order-501",
                jwt
        ));

        // 4. Server-to-server IPN validates with SSLCommerz, marks PAID, and publishes exactly 1 outbox event
        when(sslCommerzClient.validateTransaction("VAL-501")).thenReturn(new SslCommerzValidationResponse(
                "VALID", first.tranId(), "VAL-501", "725.00", "706.88", "BDT", "BDT", "725.00",
                "BANK-501", "VISA-Dutch Bangla", "VISA", "2026-12-05", null
        ));

        SslCommerzCallbackPayload ipnPayload = new SslCommerzCallbackPayload(
                first.tranId(), "VAL-501", "VALID", "725.00", "BDT", "BANK-501", "VISA-Dutch Bangla", "VISA", null, null
        );
        PaymentCallbackResult ipnResult = paymentService.handleIpn(ipnPayload);
        assertEquals(PaymentStatus.PAID, ipnResult.status());
        assertFalse(ipnResult.alreadyProcessed());

        // Verify persisted transaction and published outbox event
        PaymentTransaction savedPayment = paymentTransactionRepository.findByTranId(first.tranId()).orElseThrow();
        assertEquals(PaymentStatus.PAID, savedPayment.getStatus());
        assertEquals(501L, savedPayment.getPaidOrderId());
        assertEquals("VAL-501", savedPayment.getValId());
        assertNotNull(savedPayment.getValidatedAt());

        List<OutboxEvent> outboxEvents = outboxEventRepository.findAll();
        assertEquals(1, outboxEvents.size());
        assertTrue(outboxEvents.get(0).isPublished());
        assertEquals("payment.completed", outboxEvents.get(0).getRoutingKey());
        verify(rabbitTemplate, times(1)).convertAndSend(
                eq("payment.exchange"),
                eq("payment.completed"),
                any(PaymentEvent.class),
                any(MessagePostProcessor.class)
        );

        // 5. Duplicate browser success callback is idempotent: no second validation or second outbox event
        PaymentCallbackResult successReplay = paymentService.handleSuccessCallback(ipnPayload);
        assertEquals(PaymentStatus.PAID, successReplay.status());
        assertTrue(successReplay.alreadyProcessed());
        assertEquals(1, outboxEventRepository.count());
        verify(sslCommerzClient, times(1)).validateTransaction("VAL-501");

        // 6. Late fail callback cannot downgrade a PAID payment
        SslCommerzCallbackPayload lateFail = new SslCommerzCallbackPayload(
                first.tranId(), null, "FAILED", null, null, null, null, null, "late fail", savedPayment.getCallbackToken()
        );
        PaymentCallbackResult lateFailResult = paymentService.handleFailCallback(lateFail);
        assertEquals(PaymentStatus.PAID, lateFailResult.status());
        assertTrue(lateFailResult.alreadyProcessed());
        assertEquals(1, outboxEventRepository.count());

        // 7. Initiating a new payment with a brand-new key for an already PAID order is blocked
        assertThrows(PaymentAlreadyCompletedException.class, () ->
                paymentService.initiatePayment(req, "idem-order-501-second", jwt)
        );
    }

    @Test
    void outboxRetainsEventOnRabbitMqOutageAndPublishesOnScheduledRelay() {
        Jwt jwt = customerJwt("kc-cust-2");
        OrderSummaryDTO order = new OrderSummaryDTO(
                601L, "QM-601", "kc-cust-2", 12L, "PENDING", "PENDING", new BigDecimal("199.00")
        );
        when(orderServiceClient.getOrderForUser(601L, "user-bearer-token")).thenReturn(order);
        when(sslCommerzClient.initiateSession(any())).thenReturn(new SslCommerzSessionResponse(
                "SUCCESS", null, "session-601", "https://sandbox.sslcommerz.com/EasyCheckOut/session-601"
        ));

        PaymentInitiationResponse init = paymentService.initiatePayment(
                new InitiatePaymentRequest(601L, null, null, null, null, null, null),
                "idem-601",
                jwt
        );

        when(sslCommerzClient.validateTransaction("VAL-601")).thenReturn(new SslCommerzValidationResponse(
                "VALIDATED", init.tranId(), "VAL-601", "199.00", "194.00", "BDT", "BDT", "199.00",
                "BANK-601", "BKASH", "MOBILEBANKING", "2026-12-05", null
        ));

        // Simulate RabbitMQ outage during AFTER_COMMIT delivery
        doThrow(new AmqpConnectException(new RuntimeException("RabbitMQ down")))
                .when(rabbitTemplate).convertAndSend(
                        eq("payment.exchange"),
                        eq("payment.completed"),
                        any(PaymentEvent.class),
                        any(MessagePostProcessor.class)
                );

        PaymentCallbackResult result = paymentService.handleIpn(new SslCommerzCallbackPayload(
                init.tranId(), "VAL-601", "VALID", "199.00", "BDT", "BANK-601", "BKASH", "MOBILEBANKING", null, null
        ));

        assertEquals(PaymentStatus.PAID, result.status());
        List<OutboxEvent> afterFailure = outboxEventRepository.findAll();
        assertEquals(1, afterFailure.size());
        assertFalse(afterFailure.get(0).isPublished());
        assertEquals(1, afterFailure.get(0).getPublishAttempts());
        assertNotNull(afterFailure.get(0).getLastError());

        // RabbitMQ recovers -> scheduled relay delivers the queued outbox event
        reset(rabbitTemplate);
        outboxEventService.relayPendingEvents();

        OutboxEvent afterRelay = outboxEventRepository.findById(afterFailure.get(0).getId()).orElseThrow();
        assertTrue(afterRelay.isPublished());
        assertEquals(2, afterRelay.getPublishAttempts());
        assertNull(afterRelay.getLastError());
        verify(rabbitTemplate, times(1)).convertAndSend(
                eq("payment.exchange"),
                eq("payment.completed"),
                any(PaymentEvent.class),
                any(MessagePostProcessor.class)
        );
    }

    @Test
    void initiateWithoutExplicitIdempotencyKey_reusesActivePendingSession() {
        Jwt jwt = customerJwt("kc-cust-3");
        OrderSummaryDTO order = new OrderSummaryDTO(
                701L, "QM-701", "kc-cust-3", 12L, "PENDING", "PENDING", new BigDecimal("320.00")
        );
        when(orderServiceClient.getOrderForUser(701L, "user-bearer-token")).thenReturn(order);
        when(sslCommerzClient.initiateSession(any())).thenReturn(new SslCommerzSessionResponse(
                "SUCCESS", null, "session-701", "https://sandbox.sslcommerz.com/EasyCheckOut/session-701"
        ));

        InitiatePaymentRequest req = new InitiatePaymentRequest(701L, null, null, null, null, null, null);
        PaymentInitiationResponse first = paymentService.initiatePayment(req, null, jwt);
        PaymentInitiationResponse second = paymentService.initiatePayment(req, null, jwt);

        assertFalse(first.idempotentReplay());
        assertTrue(second.idempotentReplay());
        assertEquals(first.tranId(), second.tranId());
        verify(sslCommerzClient, times(1)).initiateSession(any());
    }
}
