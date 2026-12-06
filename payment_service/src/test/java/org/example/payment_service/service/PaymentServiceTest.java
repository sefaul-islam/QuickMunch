package org.example.payment_service.service;

import org.example.payment_service.client.OrderServiceClient;
import org.example.payment_service.client.SslCommerzClient;
import org.example.payment_service.config.SslCommerzProperties;
import org.example.payment_service.dto.*;
import org.example.payment_service.entity.PaymentTransaction;
import org.example.payment_service.enums.PaymentProvider;
import org.example.payment_service.enums.PaymentStatus;
import org.example.payment_service.exception.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private OrderServiceClient orderServiceClient;

    @Mock
    private SslCommerzClient sslCommerzClient;

    @Mock
    private PaymentPersistenceService persistenceService;

    @Captor
    private ArgumentCaptor<SslCommerzSessionRequest> sessionRequestCaptor;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        SslCommerzProperties properties = new SslCommerzProperties(
                "store-id",
                "store-pass",
                true,
                "https://sandbox.sslcommerz.com",
                "https://api.quickmunch.test",
                "BDT",
                5000,
                15000
        );
        paymentService = new PaymentService(orderServiceClient, sslCommerzClient, persistenceService, properties);
    }

    private Jwt createJwt(String subject, String email) {
        return new Jwt(
                "mock-token-value",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", subject, "email", email, "preferred_username", "alice")
        );
    }

    @Test
    void initiatePayment_createsHostedCheckoutUsingAuthoritativeOrderAmount() {
        Jwt jwt = createJwt("kc-user-1", "alice@example.com");
        OrderSummaryDTO order = new OrderSummaryDTO(
                10L, "QM-ORDER10", "kc-user-1", 3L, "PENDING", "PENDING", new BigDecimal("540.50")
        );
        PaymentTransaction reserved = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .orderNumber("QM-ORDER10")
                .userId("kc-user-1")
                .tranId("QMP1234567890ABCDEF12345")
                .idempotencyKey("idem-1")
                .provider(PaymentProvider.SSLCOMMERZ)
                .status(PaymentStatus.INITIATED)
                .amount(new BigDecimal("540.50"))
                .currency("BDT")
                .callbackToken("secret-callback-token")
                .build();
        PaymentTransaction pending = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .orderNumber("QM-ORDER10")
                .userId("kc-user-1")
                .tranId("QMP1234567890ABCDEF12345")
                .idempotencyKey("idem-1")
                .provider(PaymentProvider.SSLCOMMERZ)
                .status(PaymentStatus.PENDING)
                .amount(new BigDecimal("540.50"))
                .currency("BDT")
                .gatewaySessionKey("sess-abc")
                .gatewayPageUrl("https://sandbox.sslcommerz.com/EasyCheckOut/sess-abc")
                .callbackToken("secret-callback-token")
                .createdAt(LocalDateTime.now())
                .build();

        when(orderServiceClient.getOrderForUser(10L, "mock-token-value")).thenReturn(order);
        when(persistenceService.reservePaymentAttempt(order, "kc-user-1", "alice@example.com", "idem-1", "BDT"))
                .thenReturn(new PaymentPersistenceService.ReservationResult(reserved, false));
        when(sslCommerzClient.initiateSession(any(SslCommerzSessionRequest.class)))
                .thenReturn(new SslCommerzSessionResponse(
                        "SUCCESS", null, "sess-abc", "https://sandbox.sslcommerz.com/EasyCheckOut/sess-abc"
                ));
        when(persistenceService.markSessionCreated(
                1L, "sess-abc", "https://sandbox.sslcommerz.com/EasyCheckOut/sess-abc"
        )).thenReturn(pending);

        InitiatePaymentRequest req = new InitiatePaymentRequest(
                10L, null, "Alice", "01711111111", "Banani", "Dhaka", "Bangladesh"
        );

        PaymentInitiationResponse response = paymentService.initiatePayment(req, "idem-1", jwt);

        assertFalse(response.idempotentReplay());
        assertEquals(PaymentStatus.PENDING, response.status());
        assertEquals(new BigDecimal("540.50"), response.amount());
        assertEquals("https://sandbox.sslcommerz.com/EasyCheckOut/sess-abc", response.gatewayPageUrl());

        verify(sslCommerzClient).initiateSession(sessionRequestCaptor.capture());
        SslCommerzSessionRequest sent = sessionRequestCaptor.getValue();
        assertEquals(new BigDecimal("540.50"), sent.totalAmount());
        assertEquals("BDT", sent.currency());
        assertEquals("https://api.quickmunch.test/api/payments/sslcommerz/success?token=secret-callback-token", sent.successUrl());
        assertEquals("https://api.quickmunch.test/api/payments/sslcommerz/fail?token=secret-callback-token", sent.failUrl());
        assertEquals("https://api.quickmunch.test/api/payments/sslcommerz/cancel?token=secret-callback-token", sent.cancelUrl());
        assertEquals("https://api.quickmunch.test/api/payments/sslcommerz/ipn?token=secret-callback-token", sent.ipnUrl());
    }

    @Test
    void initiatePayment_idempotentReplay_skipsSslCommerzCall() {
        Jwt jwt = createJwt("kc-user-1", "alice@example.com");
        OrderSummaryDTO order = new OrderSummaryDTO(
                10L, "QM-ORDER10", "kc-user-1", 3L, "PENDING", "PENDING", new BigDecimal("540.50")
        );
        PaymentTransaction existing = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .orderNumber("QM-ORDER10")
                .userId("kc-user-1")
                .tranId("QMPEXISTING")
                .provider(PaymentProvider.SSLCOMMERZ)
                .status(PaymentStatus.PENDING)
                .amount(new BigDecimal("540.50"))
                .currency("BDT")
                .gatewayPageUrl("https://sandbox.sslcommerz.com/EasyCheckOut/existing")
                .build();

        when(orderServiceClient.getOrderForUser(10L, "mock-token-value")).thenReturn(order);
        when(persistenceService.reservePaymentAttempt(order, "kc-user-1", "alice@example.com", "idem-1", "BDT"))
                .thenReturn(new PaymentPersistenceService.ReservationResult(existing, true));

        PaymentInitiationResponse response = paymentService.initiatePayment(
                new InitiatePaymentRequest(10L, null, null, null, null, null, null),
                "idem-1",
                jwt
        );

        assertTrue(response.idempotentReplay());
        assertEquals("QMPEXISTING", response.tranId());
        verifyNoInteractions(sslCommerzClient);
    }

    @Test
    void initiatePayment_rejectsOrderOwnedByAnotherUser() {
        Jwt jwt = createJwt("kc-user-1", "alice@example.com");
        OrderSummaryDTO order = new OrderSummaryDTO(
                10L, "QM-ORDER10", "kc-other-user", 3L, "PENDING", "PENDING", new BigDecimal("100.00")
        );
        when(orderServiceClient.getOrderForUser(10L, "mock-token-value")).thenReturn(order);

        assertThrows(AccessDeniedException.class, () -> paymentService.initiatePayment(
                new InitiatePaymentRequest(10L, null, null, null, null, null, null),
                "idem-1",
                jwt
        ));
        verifyNoInteractions(persistenceService, sslCommerzClient);
    }

    @Test
    void initiatePayment_rejectsAlreadyPaidOrder() {
        Jwt jwt = createJwt("kc-user-1", "alice@example.com");
        OrderSummaryDTO order = new OrderSummaryDTO(
                10L, "QM-ORDER10", "kc-user-1", 3L, "CONFIRMED", "PAID", new BigDecimal("100.00")
        );
        when(orderServiceClient.getOrderForUser(10L, "mock-token-value")).thenReturn(order);

        assertThrows(PaymentAlreadyCompletedException.class, () -> paymentService.initiatePayment(
                new InitiatePaymentRequest(10L, null, null, null, null, null, null),
                "idem-1",
                jwt
        ));
        verifyNoInteractions(persistenceService, sslCommerzClient);
    }

    @Test
    void initiatePayment_marksInitiationFailedWhenGatewayRejectsSession() {
        Jwt jwt = createJwt("kc-user-1", "alice@example.com");
        OrderSummaryDTO order = new OrderSummaryDTO(
                10L, "QM-ORDER10", "kc-user-1", 3L, "PENDING", "PENDING", new BigDecimal("100.00")
        );
        PaymentTransaction reserved = PaymentTransaction.builder()
                .id(7L)
                .orderId(10L)
                .orderNumber("QM-ORDER10")
                .userId("kc-user-1")
                .tranId("QMPFAILEDINIT")
                .provider(PaymentProvider.SSLCOMMERZ)
                .status(PaymentStatus.INITIATED)
                .amount(new BigDecimal("100.00"))
                .currency("BDT")
                .callbackToken("tok-1")
                .build();

        when(orderServiceClient.getOrderForUser(10L, "mock-token-value")).thenReturn(order);
        when(persistenceService.reservePaymentAttempt(order, "kc-user-1", "alice@example.com", "idem-fail", "BDT"))
                .thenReturn(new PaymentPersistenceService.ReservationResult(reserved, false));
        when(sslCommerzClient.initiateSession(any()))
                .thenReturn(new SslCommerzSessionResponse("FAILED", "Invalid store credentials", null, null));

        assertThrows(PaymentGatewayException.class, () -> paymentService.initiatePayment(
                new InitiatePaymentRequest(10L, null, null, null, null, null, null),
                "idem-fail",
                jwt
        ));
        verify(persistenceService).markInitiationFailed(eq(7L), anyString());
    }

    @Test
    void handleIpn_rejectsAmountMismatchDuringServerSideValidation() {
        PaymentTransaction pending = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .tranId("QMP100")
                .status(PaymentStatus.PENDING)
                .amount(new BigDecimal("500.00"))
                .currency("BDT")
                .callbackToken("tok-1")
                .build();

        when(persistenceService.getByTranId("QMP100")).thenReturn(pending);
        when(sslCommerzClient.validateTransaction("VAL-999")).thenReturn(new SslCommerzValidationResponse(
                "VALID", "QMP100", "VAL-999", "50.00", "48.00", "BDT", "BDT", "50.00",
                "BANK-1", "VISA", "VISA", "2026-12-05", null
        ));

        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                "QMP100", "VAL-999", "VALID", "50.00", "BDT", "BANK-1", "VISA", "VISA", null, null
        );

        assertThrows(PaymentValidationException.class, () -> paymentService.handleIpn(payload));
        verify(persistenceService, never()).completeValidatedPayment(any(), any());
    }

    @Test
    void handleIpn_rejectsCurrencyMismatchDuringServerSideValidation() {
        PaymentTransaction pending = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .tranId("QMP100")
                .status(PaymentStatus.PENDING)
                .amount(new BigDecimal("500.00"))
                .currency("BDT")
                .callbackToken("tok-1")
                .build();

        when(persistenceService.getByTranId("QMP100")).thenReturn(pending);
        when(sslCommerzClient.validateTransaction("VAL-999")).thenReturn(new SslCommerzValidationResponse(
                "VALID", "QMP100", "VAL-999", "500.00", "485.00", "USD", "USD", "500.00",
                "BANK-1", "VISA", "VISA", "2026-12-05", null
        ));

        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                "QMP100", "VAL-999", "VALID", "500.00", "USD", "BANK-1", "VISA", "VISA", null, null
        );

        assertThrows(PaymentValidationException.class, () -> paymentService.handleIpn(payload));
        verify(persistenceService, never()).completeValidatedPayment(any(), any());
    }

    @Test
    void handleIpn_rejectsInvalidGatewayValidationStatus() {
        PaymentTransaction pending = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .tranId("QMP100")
                .status(PaymentStatus.PENDING)
                .amount(new BigDecimal("500.00"))
                .currency("BDT")
                .callbackToken("tok-1")
                .build();

        when(persistenceService.getByTranId("QMP100")).thenReturn(pending);
        when(sslCommerzClient.validateTransaction("VAL-BAD")).thenReturn(new SslCommerzValidationResponse(
                "INVALID_TRANSACTION", "QMP100", "VAL-BAD", "500.00", null, "BDT", "BDT", "500.00",
                null, null, null, null, "Not found"
        ));

        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                "QMP100", "VAL-BAD", "VALID", "500.00", "BDT", null, null, null, null, null
        );

        assertThrows(PaymentValidationException.class, () -> paymentService.handleIpn(payload));
        verify(persistenceService, never()).completeValidatedPayment(any(), any());
    }

    @Test
    void handleIpn_completesPaymentWhenServerSideValidationMatches() {
        PaymentTransaction pending = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .tranId("QMP100")
                .status(PaymentStatus.PENDING)
                .amount(new BigDecimal("500.00"))
                .currency("BDT")
                .callbackToken("tok-1")
                .build();
        SslCommerzValidationResponse validation = new SslCommerzValidationResponse(
                "VALIDATED", "QMP100", "VAL-OK", "500.0", "487.50", "BDT", "BDT", "500.0",
                "BANK-1", "BKASH-BKash", "MOBILEBANKING", "2026-12-05", null
        );
        PaymentCallbackResult expected = new PaymentCallbackResult(
                "QMP100", 10L, PaymentStatus.PAID, false, "Payment validated and completed"
        );

        when(persistenceService.getByTranId("QMP100")).thenReturn(pending);
        when(sslCommerzClient.validateTransaction("VAL-OK")).thenReturn(validation);
        when(persistenceService.completeValidatedPayment("QMP100", validation)).thenReturn(expected);

        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                "QMP100", "VAL-OK", "VALID", "500.00", "BDT", "BANK-1", "BKASH-BKash", "MOBILEBANKING", null, null
        );

        PaymentCallbackResult result = paymentService.handleIpn(payload);
        assertEquals(PaymentStatus.PAID, result.status());
        assertFalse(result.alreadyProcessed());
        verify(persistenceService).completeValidatedPayment("QMP100", validation);
    }

    @Test
    void handleFailCallback_rejectsSpoofedRequestWithoutValidToken() {
        PaymentTransaction pending = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .tranId("QMP100")
                .status(PaymentStatus.PENDING)
                .callbackToken("expected-secret-token")
                .build();

        when(persistenceService.getByTranId("QMP100")).thenReturn(pending);

        SslCommerzCallbackPayload spoofed = new SslCommerzCallbackPayload(
                "QMP100", null, "FAILED", null, null, null, null, null, "spoof", "wrong-token"
        );

        assertThrows(InvalidCallbackTokenException.class, () -> paymentService.handleFailCallback(spoofed));
        verify(persistenceService, never()).markPaymentFailed(any(), any(), any());
    }

    @Test
    void getPaymentByTranId_enforcesOwnershipUnlessAdmin() {
        PaymentTransaction payment = PaymentTransaction.builder()
                .id(1L)
                .orderId(10L)
                .orderNumber("QM-10")
                .userId("kc-owner")
                .tranId("QMP100")
                .provider(PaymentProvider.SSLCOMMERZ)
                .status(PaymentStatus.PAID)
                .amount(new BigDecimal("100.00"))
                .currency("BDT")
                .build();

        when(persistenceService.getByTranId("QMP100")).thenReturn(payment);

        assertThrows(AccessDeniedException.class,
                () -> paymentService.getPaymentByTranId("QMP100", "kc-other", false));

        PaymentResponse ownerResult = paymentService.getPaymentByTranId("QMP100", "kc-owner", false);
        assertEquals("QMP100", ownerResult.tranId());

        PaymentResponse adminResult = paymentService.getPaymentByTranId("QMP100", "kc-admin", true);
        assertEquals("QMP100", adminResult.tranId());
    }
}
