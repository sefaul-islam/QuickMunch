package org.example.payment_service.controller;

import org.example.payment_service.config.PaymentRedirectProperties;
import org.example.payment_service.config.SecurityConfig;
import org.example.payment_service.dto.PaymentCallbackResult;
import org.example.payment_service.dto.PaymentInitiationResponse;
import org.example.payment_service.dto.PaymentResponse;
import org.example.payment_service.enums.PaymentProvider;
import org.example.payment_service.enums.PaymentStatus;
import org.example.payment_service.exception.GlobalExceptionHandler;
import org.example.payment_service.exception.InvalidCallbackTokenException;
import org.example.payment_service.exception.PaymentValidationException;
import org.example.payment_service.service.PaymentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(PaymentController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, PaymentControllerTest.PropsConfig.class})
class PaymentControllerTest {

    @EnableConfigurationProperties(PaymentRedirectProperties.class)
    static class PropsConfig {
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("POST /api/payments/initiate requires authentication")
    void initiatePayment_withoutJwt_returnsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/payments/initiate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": 10}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/payments/initiate returns 201 on fresh session and 200 on idempotent replay")
    void initiatePayment_withJwt_returnsCreatedAndReplayOk() throws Exception {
        PaymentInitiationResponse created = new PaymentInitiationResponse(
                1L, 10L, "QM-10", "QMP100", new BigDecimal("250.00"), "BDT",
                PaymentStatus.PENDING, PaymentProvider.SSLCOMMERZ,
                "https://sandbox.sslcommerz.com/EasyCheckOut/sess-1", false, LocalDateTime.now()
        );
        PaymentInitiationResponse replay = new PaymentInitiationResponse(
                1L, 10L, "QM-10", "QMP100", new BigDecimal("250.00"), "BDT",
                PaymentStatus.PENDING, PaymentProvider.SSLCOMMERZ,
                "https://sandbox.sslcommerz.com/EasyCheckOut/sess-1", true, LocalDateTime.now()
        );

        when(paymentService.initiatePayment(any(), eq("idem-key-1"), any()))
                .thenReturn(created)
                .thenReturn(replay);

        mockMvc.perform(post("/api/payments/initiate")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-user-1")))
                        .header("Idempotency-Key", "idem-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": 10}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tranId").value("QMP100"))
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        mockMvc.perform(post("/api/payments/initiate")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("kc-user-1")))
                        .header("Idempotency-Key", "idem-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": 10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));
    }

    @Test
    @DisplayName("POST /api/payments/initiate validates request payload")
    void initiatePayment_invalidPayload_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/payments/initiate")
                        .with(jwt().jwt(j -> j.subject("kc-user-1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": -5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.orderId").exists());
    }

    @Test
    @DisplayName("POST /api/payments/sslcommerz/ipn is publicly reachable without JWT")
    void handleIpn_withoutJwt_returnsOk() throws Exception {
        when(paymentService.handleIpn(any())).thenReturn(new PaymentCallbackResult(
                "QMP100", 10L, PaymentStatus.PAID, false, "Payment validated and completed"
        ));

        mockMvc.perform(post("/api/payments/sslcommerz/ipn")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("tran_id", "QMP100")
                        .param("val_id", "VAL-1")
                        .param("status", "VALID"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.tranId").value("QMP100"));
    }

    @Test
    @DisplayName("POST /api/payments/sslcommerz/success redirects to frontend successUrl when validated")
    void handleSuccessCallback_valid_redirectsToFrontendSuccess() throws Exception {
        when(paymentService.handleSuccessCallback(any())).thenReturn(new PaymentCallbackResult(
                "QMP100", 10L, PaymentStatus.PAID, false, "Payment validated and completed"
        ));

        mockMvc.perform(post("/api/payments/sslcommerz/success")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("tran_id", "QMP100")
                        .param("val_id", "VAL-1"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        containsString("http://localhost:5173/payment/success?orderId=10&tranId=QMP100&status=PAID")));
    }

    @Test
    @DisplayName("POST /api/payments/sslcommerz/success redirects to frontend failUrl when validation fails")
    void handleSuccessCallback_validationFails_redirectsToFrontendFail() throws Exception {
        when(paymentService.handleSuccessCallback(any()))
                .thenThrow(new PaymentValidationException("Amount mismatch"));

        mockMvc.perform(post("/api/payments/sslcommerz/success")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("tran_id", "QMP100")
                        .param("val_id", "VAL-BAD"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        containsString("http://localhost:5173/payment/fail?tranId=QMP100&status=VALIDATION_FAILED")));
    }

    @Test
    @DisplayName("POST /api/payments/sslcommerz/fail rejects invalid token with 403")
    void handleFailCallback_invalidToken_returnsForbidden() throws Exception {
        when(paymentService.handleFailCallback(any()))
                .thenThrow(new InvalidCallbackTokenException("Invalid callback verification token"));

        mockMvc.perform(post("/api/payments/sslcommerz/fail")
                        .param("tran_id", "QMP100")
                        .param("token", "bad-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/payments/sslcommerz/cancel redirects to frontend cancelUrl")
    void handleCancelCallback_validToken_redirectsToCancel() throws Exception {
        when(paymentService.handleCancelCallback(any())).thenReturn(new PaymentCallbackResult(
                "QMP100", 10L, PaymentStatus.CANCELLED, false, "Payment marked as cancelled"
        ));

        mockMvc.perform(post("/api/payments/sslcommerz/cancel")
                        .param("tran_id", "QMP100")
                        .param("token", "good-token"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        containsString("http://localhost:5173/payment/cancel?orderId=10&tranId=QMP100&status=CANCELLED")));
    }

    @Test
    @DisplayName("GET /api/payments/{tranId} returns payment details for authenticated user")
    void getPaymentByTranId_withJwt_returnsOk() throws Exception {
        PaymentResponse response = new PaymentResponse(
                1L, 10L, "QM-10", "QMP100", new BigDecimal("250.00"), "BDT",
                PaymentStatus.PAID, PaymentProvider.SSLCOMMERZ, "VISA", "VISA", "BANK-1",
                null, LocalDateTime.now(), LocalDateTime.now(), LocalDateTime.now()
        );
        when(paymentService.getPaymentByTranId("QMP100", "kc-admin", true)).thenReturn(response);

        mockMvc.perform(get("/api/payments/QMP100")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("kc-admin"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tranId").value("QMP100"))
                .andExpect(jsonPath("$.status").value("PAID"));
    }
}
