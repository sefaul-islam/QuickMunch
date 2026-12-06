package org.example.payment_service.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.payment_service.config.PaymentRedirectProperties;
import org.example.payment_service.dto.*;
import org.example.payment_service.enums.PaymentStatus;
import org.example.payment_service.exception.PaymentGatewayException;
import org.example.payment_service.exception.PaymentValidationException;
import org.example.payment_service.service.PaymentService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Slf4j
public class PaymentController {

    private final PaymentService paymentService;
    private final PaymentRedirectProperties redirectProperties;

    @PostMapping("/initiate")
    public ResponseEntity<PaymentInitiationResponse> initiatePayment(
            @Valid @RequestBody InitiatePaymentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt
    ) {
        PaymentInitiationResponse response = paymentService.initiatePayment(request, idempotencyKey, jwt);
        HttpStatus status = response.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/my")
    public ResponseEntity<List<PaymentResponse>> getMyPayments(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(paymentService.getMyPayments(jwt.getSubject()));
    }

    @GetMapping("/order/{orderId}")
    public ResponseEntity<List<PaymentResponse>> getPaymentsByOrder(
            @PathVariable Long orderId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                paymentService.getPaymentsByOrderId(orderId, jwt.getSubject(), hasAdminAuthority(authentication))
        );
    }

    @GetMapping("/{tranId}")
    public ResponseEntity<PaymentResponse> getPaymentByTranId(
            @PathVariable String tranId,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                paymentService.getPaymentByTranId(tranId, jwt.getSubject(), hasAdminAuthority(authentication))
        );
    }

    @PostMapping("/sslcommerz/ipn")
    public ResponseEntity<PaymentCallbackResult> handleIpn(
            @RequestParam(value = "tran_id", required = false) String tranId,
            @RequestParam(value = "val_id", required = false) String valId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "amount", required = false) String amount,
            @RequestParam(value = "currency", required = false) String currency,
            @RequestParam(value = "bank_tran_id", required = false) String bankTranId,
            @RequestParam(value = "card_type", required = false) String cardType,
            @RequestParam(value = "card_brand", required = false) String cardBrand,
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "token", required = false) String token
    ) {
        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                tranId, valId, status, amount, currency, bankTranId, cardType, cardBrand, error, token
        );
        return ResponseEntity.ok(paymentService.handleIpn(payload));
    }

    @RequestMapping(value = "/sslcommerz/success", method = {RequestMethod.POST, RequestMethod.GET})
    public ResponseEntity<Void> handleSuccessCallback(
            @RequestParam(value = "tran_id", required = false) String tranId,
            @RequestParam(value = "val_id", required = false) String valId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "amount", required = false) String amount,
            @RequestParam(value = "currency", required = false) String currency,
            @RequestParam(value = "bank_tran_id", required = false) String bankTranId,
            @RequestParam(value = "card_type", required = false) String cardType,
            @RequestParam(value = "card_brand", required = false) String cardBrand,
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "token", required = false) String token
    ) {
        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                tranId, valId, status, amount, currency, bankTranId, cardType, cardBrand, error, token
        );
        try {
            PaymentCallbackResult result = paymentService.handleSuccessCallback(payload);
            String targetBase = result.status() == PaymentStatus.PAID
                    ? redirectProperties.successUrl()
                    : redirectProperties.failUrl();
            return seeOtherRedirect(buildFrontendRedirectUri(
                    targetBase, result.orderId(), result.tranId(), result.status().name()
            ));
        } catch (PaymentValidationException | PaymentGatewayException ex) {
            log.warn("Success callback validation failed for tranId={}: {}", tranId, ex.getMessage());
            return seeOtherRedirect(buildFrontendRedirectUri(
                    redirectProperties.failUrl(), null, tranId, "VALIDATION_FAILED"
            ));
        }
    }

    @RequestMapping(value = "/sslcommerz/fail", method = {RequestMethod.POST, RequestMethod.GET})
    public ResponseEntity<Void> handleFailCallback(
            @RequestParam(value = "tran_id", required = false) String tranId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "token", required = false) String token
    ) {
        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                tranId, null, status, null, null, null, null, null, error, token
        );
        PaymentCallbackResult result = paymentService.handleFailCallback(payload);
        String targetBase = result.status() == PaymentStatus.PAID
                ? redirectProperties.successUrl()
                : redirectProperties.failUrl();
        return seeOtherRedirect(buildFrontendRedirectUri(
                targetBase, result.orderId(), result.tranId(), result.status().name()
        ));
    }

    @RequestMapping(value = "/sslcommerz/cancel", method = {RequestMethod.POST, RequestMethod.GET})
    public ResponseEntity<Void> handleCancelCallback(
            @RequestParam(value = "tran_id", required = false) String tranId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "token", required = false) String token
    ) {
        SslCommerzCallbackPayload payload = new SslCommerzCallbackPayload(
                tranId, null, status, null, null, null, null, null, error, token
        );
        PaymentCallbackResult result = paymentService.handleCancelCallback(payload);
        String targetBase = result.status() == PaymentStatus.PAID
                ? redirectProperties.successUrl()
                : redirectProperties.cancelUrl();
        return seeOtherRedirect(buildFrontendRedirectUri(
                targetBase, result.orderId(), result.tranId(), result.status().name()
        ));
    }

    private ResponseEntity<Void> seeOtherRedirect(URI location) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .header(HttpHeaders.LOCATION, location.toString())
                .build();
    }

    private URI buildFrontendRedirectUri(String baseUrl, Long orderId, String tranId, String status) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(baseUrl);
        if (orderId != null) {
            builder.queryParam("orderId", orderId);
        }
        if (tranId != null && !tranId.isBlank()) {
            builder.queryParam("tranId", tranId);
        }
        if (status != null && !status.isBlank()) {
            builder.queryParam("status", status);
        }
        return builder.build().encode().toUri();
    }

    private boolean hasAdminAuthority(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
