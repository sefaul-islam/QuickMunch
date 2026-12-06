package org.example.payment_service.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.payment_service.client.OrderServiceClient;
import org.example.payment_service.client.SslCommerzClient;
import org.example.payment_service.config.SslCommerzProperties;
import org.example.payment_service.dto.*;
import org.example.payment_service.entity.PaymentTransaction;
import org.example.payment_service.enums.PaymentStatus;
import org.example.payment_service.exception.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private static final Set<String> VALID_GATEWAY_STATUSES = Set.of("VALID", "VALIDATED");
    private static final Set<String> NON_PAYABLE_ORDER_STATUSES = Set.of("CANCELLED", "DELIVERED");
    private static final Set<String> NON_PAYABLE_ORDER_PAYMENT_STATUSES = Set.of("PAID", "REFUNDED");

    private final OrderServiceClient orderServiceClient;
    private final SslCommerzClient sslCommerzClient;
    private final PaymentPersistenceService persistenceService;
    private final SslCommerzProperties sslCommerzProperties;

    public PaymentInitiationResponse initiatePayment(
            InitiatePaymentRequest request,
            String idempotencyKeyHeader,
            Jwt jwt
    ) {
        String userId = jwt.getSubject();
        if (userId == null || userId.isBlank()) {
            throw new AccessDeniedException("Authenticated subject is missing");
        }

        // Fetch authoritative order details outside any database transaction.
        OrderSummaryDTO order = orderServiceClient.getOrderForUser(request.orderId(), jwt.getTokenValue());
        validateOrderPayable(order, userId);

        String explicitIdempotencyKey = resolveExplicitIdempotencyKey(idempotencyKeyHeader, request.idempotencyKey());
        String customerEmail = jwt.getClaimAsString("email");
        PaymentPersistenceService.ReservationResult reservation =
                reserveWithConcurrencyHandling(order, userId, customerEmail, explicitIdempotencyKey);

        if (reservation.existingReplay()) {
            return mapToInitiationResponse(reservation.payment(), true);
        }

        PaymentTransaction reservedPayment = reservation.payment();
        SslCommerzSessionRequest sessionRequest = buildSessionRequest(reservedPayment, request, jwt);

        try {
            SslCommerzSessionResponse gatewayResponse = sslCommerzClient.initiateSession(sessionRequest);
            if (gatewayResponse == null
                    || !"SUCCESS".equalsIgnoreCase(gatewayResponse.status())
                    || !isValidGatewayUrl(gatewayResponse.gatewayPageUrl())) {
                String reason = gatewayResponse != null && gatewayResponse.failedReason() != null
                        ? gatewayResponse.failedReason()
                        : "Gateway rejected payment session creation";
                throw new PaymentGatewayException("Payment gateway session creation failed: " + reason);
            }

            PaymentTransaction pendingPayment = persistenceService.markSessionCreated(
                    reservedPayment.getId(),
                    gatewayResponse.sessionKey(),
                    gatewayResponse.gatewayPageUrl()
            );
            return mapToInitiationResponse(pendingPayment, false);
        } catch (PaymentGatewayException ex) {
            persistenceService.markInitiationFailed(reservedPayment.getId(), ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            persistenceService.markInitiationFailed(reservedPayment.getId(), ex.getMessage());
            throw new PaymentGatewayException("Unexpected error while creating payment session", ex);
        }
    }

    public PaymentCallbackResult handleIpn(SslCommerzCallbackPayload payload) {
        String tranId = requireTranId(payload);
        PaymentTransaction payment = persistenceService.getByTranId(tranId);

        if (payment.getStatus().isTerminal()) {
            return new PaymentCallbackResult(
                    payment.getTranId(),
                    payment.getOrderId(),
                    payment.getStatus(),
                    true,
                    "IPN ignored: payment already finalized in status " + payment.getStatus()
            );
        }

        String status = normalizeUpper(payload.status());
        if ("FAILED".equals(status) || "UNATTEMPTED".equals(status) || "EXPIRED".equals(status)) {
            verifyCallbackToken(payment, payload.callbackToken());
            return persistenceService.markPaymentFailed(tranId, status, payload.error());
        }
        if ("CANCELLED".equals(status)) {
            verifyCallbackToken(payment, payload.callbackToken());
            return persistenceService.markPaymentCancelled(tranId, payload.error());
        }

        // For VALID / VALIDATED (or any non-failure IPN), always perform server-to-server validation.
        return validateAndComplete(payment, payload);
    }

    public PaymentCallbackResult handleSuccessCallback(SslCommerzCallbackPayload payload) {
        String tranId = requireTranId(payload);
        PaymentTransaction payment = persistenceService.getByTranId(tranId);

        if (payment.getStatus() == PaymentStatus.PAID) {
            return new PaymentCallbackResult(
                    payment.getTranId(),
                    payment.getOrderId(),
                    PaymentStatus.PAID,
                    true,
                    "Payment was already validated and completed"
            );
        }
        if (payment.getStatus().isTerminal()) {
            return new PaymentCallbackResult(
                    payment.getTranId(),
                    payment.getOrderId(),
                    payment.getStatus(),
                    true,
                    "Payment already finalized in status " + payment.getStatus()
            );
        }

        return validateAndComplete(payment, payload);
    }

    public PaymentCallbackResult handleFailCallback(SslCommerzCallbackPayload payload) {
        String tranId = requireTranId(payload);
        PaymentTransaction payment = persistenceService.getByTranId(tranId);
        verifyCallbackToken(payment, payload.callbackToken());
        return persistenceService.markPaymentFailed(tranId, payload.status(), payload.error());
    }

    public PaymentCallbackResult handleCancelCallback(SslCommerzCallbackPayload payload) {
        String tranId = requireTranId(payload);
        PaymentTransaction payment = persistenceService.getByTranId(tranId);
        verifyCallbackToken(payment, payload.callbackToken());
        return persistenceService.markPaymentCancelled(tranId, payload.error());
    }

    public PaymentResponse getPaymentByTranId(String tranId, String requesterKeycloakId, boolean isAdmin) {
        PaymentTransaction payment = persistenceService.getByTranId(tranId);
        if (!isAdmin && !payment.getUserId().equals(requesterKeycloakId)) {
            throw new AccessDeniedException("You do not have permission to view this payment");
        }
        return mapToResponse(payment);
    }

    public List<PaymentResponse> getPaymentsByOrderId(Long orderId, String requesterKeycloakId, boolean isAdmin) {
        List<PaymentTransaction> payments = isAdmin
                ? persistenceService.findByOrderId(orderId)
                : persistenceService.findByOrderIdAndUserId(orderId, requesterKeycloakId);
        return payments.stream()
                .map(this::mapToResponse)
                .toList();
    }

    public List<PaymentResponse> getMyPayments(String requesterKeycloakId) {
        return persistenceService.findByUserId(requesterKeycloakId).stream()
                .map(this::mapToResponse)
                .toList();
    }

    private PaymentCallbackResult validateAndComplete(
            PaymentTransaction payment,
            SslCommerzCallbackPayload payload
    ) {
        if (payload.valId() == null || payload.valId().isBlank()) {
            throw new PaymentValidationException("Missing SSLCommerz val_id for server-side validation");
        }

        String valId = payload.valId().trim();
        // Server-to-server validation OUTSIDE any database transaction.
        SslCommerzValidationResponse validation = sslCommerzClient.validateTransaction(valId);
        verifyGatewayValidationResponse(payment, valId, validation);

        return persistenceService.completeValidatedPayment(payment.getTranId(), validation);
    }

    private void verifyGatewayValidationResponse(
            PaymentTransaction payment,
            String requestedValId,
            SslCommerzValidationResponse validation
    ) {
        if (validation == null) {
            throw new PaymentValidationException("Empty validation response from payment gateway");
        }

        String gatewayStatus = normalizeUpper(validation.status());
        if (!VALID_GATEWAY_STATUSES.contains(gatewayStatus)) {
            throw new PaymentValidationException(
                    "Payment validation failed with gateway status: " + validation.status()
            );
        }

        if (validation.tranId() == null || !payment.getTranId().equals(validation.tranId().trim())) {
            throw new PaymentValidationException("Validated transaction ID does not match payment record");
        }

        if (validation.valId() == null || !requestedValId.equals(validation.valId().trim())) {
            throw new PaymentValidationException("Validated val_id does not match callback val_id");
        }

        BigDecimal validatedAmount = parseRequiredDecimal(validation.amount(), "amount");
        if (validatedAmount.compareTo(payment.getAmount()) != 0) {
            log.warn("Payment amount mismatch for tranId={}: expected={}, validated={}",
                    payment.getTranId(), payment.getAmount(), validatedAmount);
            throw new PaymentValidationException("Validated payment amount does not match expected order amount");
        }

        String validatedCurrency = resolveValidatedCurrency(validation);
        if (validatedCurrency == null || !payment.getCurrency().equalsIgnoreCase(validatedCurrency)) {
            log.warn("Payment currency mismatch for tranId={}: expected={}, validated={}",
                    payment.getTranId(), payment.getCurrency(), validatedCurrency);
            throw new PaymentValidationException("Validated payment currency does not match expected currency");
        }
    }

    private String resolveValidatedCurrency(SslCommerzValidationResponse validation) {
        if (validation.currency() != null && !validation.currency().isBlank()) {
            return validation.currency().trim();
        }
        if (validation.currencyType() != null && !validation.currencyType().isBlank()) {
            return validation.currencyType().trim();
        }
        return null;
    }

    private BigDecimal parseRequiredDecimal(String raw, String fieldName) {
        if (raw == null || raw.isBlank()) {
            throw new PaymentValidationException("Validated " + fieldName + " is missing from gateway response");
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            throw new PaymentValidationException("Validated " + fieldName + " is not a valid number");
        }
    }

    private PaymentPersistenceService.ReservationResult reserveWithConcurrencyHandling(
            OrderSummaryDTO order,
            String userId,
            String customerEmail,
            String explicitIdempotencyKey
    ) {
        try {
            return persistenceService.reservePaymentAttempt(
                    order,
                    userId,
                    customerEmail,
                    explicitIdempotencyKey,
                    sslCommerzProperties.currency()
            );
        } catch (DataIntegrityViolationException ex) {
            if (explicitIdempotencyKey != null && !explicitIdempotencyKey.isBlank()) {
                return persistenceService.findExistingByIdempotencyKey(userId, explicitIdempotencyKey, order.id());
            }
            throw new IdempotencyConflictException("Concurrent payment initiation detected; please retry");
        }
    }

    private void validateOrderPayable(OrderSummaryDTO order, String userId) {
        if (order.userId() == null || !order.userId().equals(userId)) {
            throw new AccessDeniedException("Order does not belong to the authenticated user");
        }
        if (order.status() != null && NON_PAYABLE_ORDER_STATUSES.contains(normalizeUpper(order.status()))) {
            throw new InvalidPaymentStateException("Order cannot be paid in status: " + order.status());
        }
        if (order.paymentStatus() != null
                && NON_PAYABLE_ORDER_PAYMENT_STATUSES.contains(normalizeUpper(order.paymentStatus()))) {
            throw new PaymentAlreadyCompletedException(order.id());
        }
        if (order.totalAmount() == null || order.totalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidPaymentStateException("Order total amount must be greater than zero");
        }
    }

    private SslCommerzSessionRequest buildSessionRequest(
            PaymentTransaction payment,
            InitiatePaymentRequest request,
            Jwt jwt
    ) {
        String callbackBase = sslCommerzProperties.resolveCallbackBaseUrl();
        String token = payment.getCallbackToken();

        String successUrl = buildCallbackUrl(callbackBase, "/api/payments/sslcommerz/success", token);
        String failUrl = buildCallbackUrl(callbackBase, "/api/payments/sslcommerz/fail", token);
        String cancelUrl = buildCallbackUrl(callbackBase, "/api/payments/sslcommerz/cancel", token);
        String ipnUrl = buildCallbackUrl(callbackBase, "/api/payments/sslcommerz/ipn", token);

        String customerEmail = firstNonBlank(jwt.getClaimAsString("email"), "customer@quickmunch.local");
        String customerName = firstNonBlank(
                request.customerName(),
                jwt.getClaimAsString("name"),
                jwt.getClaimAsString("preferred_username"),
                "QuickMunch Customer"
        );
        String customerPhone = firstNonBlank(request.customerPhone(), "01700000000");
        String customerAddress = firstNonBlank(request.customerAddress(), "Dhaka");
        String customerCity = firstNonBlank(request.customerCity(), "Dhaka");
        String customerCountry = firstNonBlank(request.customerCountry(), "Bangladesh");

        return new SslCommerzSessionRequest(
                payment.getTranId(),
                payment.getAmount(),
                payment.getCurrency(),
                successUrl,
                failUrl,
                cancelUrl,
                ipnUrl,
                "QuickMunch Order " + payment.getOrderNumber(),
                customerName,
                customerEmail,
                customerPhone,
                customerAddress,
                customerCity,
                customerCountry
        );
    }

    private String buildCallbackUrl(String callbackBase, String path, String token) {
        return UriComponentsBuilder.fromUriString(callbackBase)
                .path(path)
                .queryParam("token", token)
                .build()
                .encode()
                .toUriString();
    }

    private void verifyCallbackToken(PaymentTransaction payment, String providedToken) {
        if (providedToken == null || providedToken.isBlank()) {
            throw new InvalidCallbackTokenException("Missing callback verification token");
        }
        byte[] expectedBytes = payment.getCallbackToken().getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = providedToken.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedBytes, providedBytes)) {
            throw new InvalidCallbackTokenException("Invalid callback verification token");
        }
    }

    private String requireTranId(SslCommerzCallbackPayload payload) {
        if (payload == null || payload.tranId() == null || payload.tranId().isBlank()) {
            throw new PaymentValidationException("Missing tran_id in SSLCommerz callback");
        }
        return payload.tranId().trim();
    }

    private String resolveExplicitIdempotencyKey(String headerKey, String bodyKey) {
        if (headerKey != null && !headerKey.isBlank()) {
            String trimmed = headerKey.trim();
            if (trimmed.length() > 128) {
                throw new IllegalArgumentException("Idempotency-Key header must not exceed 128 characters");
            }
            return trimmed;
        }
        if (bodyKey != null && !bodyKey.isBlank()) {
            return bodyKey.trim();
        }
        return null;
    }

    private boolean isValidGatewayUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme();
            return ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private String normalizeUpper(String value) {
        return value == null ? "" : value.trim().toUpperCase();
    }

    private String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return "";
    }

    private PaymentInitiationResponse mapToInitiationResponse(PaymentTransaction payment, boolean idempotentReplay) {
        return new PaymentInitiationResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getOrderNumber(),
                payment.getTranId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getProvider(),
                payment.getGatewayPageUrl(),
                idempotentReplay,
                payment.getCreatedAt()
        );
    }

    private PaymentResponse mapToResponse(PaymentTransaction payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getOrderNumber(),
                payment.getTranId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getProvider(),
                payment.getCardType(),
                payment.getCardBrand(),
                payment.getBankTranId(),
                payment.getFailureReason(),
                payment.getValidatedAt(),
                payment.getCreatedAt(),
                payment.getUpdatedAt()
        );
    }
}
