package org.example.payment_service.service;

import lombok.RequiredArgsConstructor;
import org.example.payment_service.dto.OrderSummaryDTO;
import org.example.payment_service.dto.PaymentCallbackResult;
import org.example.payment_service.dto.SslCommerzValidationResponse;
import org.example.payment_service.entity.PaymentTransaction;
import org.example.payment_service.enums.PaymentProvider;
import org.example.payment_service.enums.PaymentStatus;
import org.example.payment_service.exception.IdempotencyConflictException;
import org.example.payment_service.exception.InvalidPaymentStateException;
import org.example.payment_service.exception.PaymentAlreadyCompletedException;
import org.example.payment_service.exception.PaymentNotFoundException;
import org.example.payment_service.repository.PaymentTransactionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Owns all local transactional boundaries for payment persistence and outbox enqueuing.
 * Remote HTTP calls must never be executed inside these transactional methods.
 */
@Service
@RequiredArgsConstructor
public class PaymentPersistenceService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentOutboxEventService outboxEventService;

    @Value("${payment.session-reuse-window-minutes:25}")
    private long sessionReuseWindowMinutes;

    public record ReservationResult(PaymentTransaction payment, boolean existingReplay) {
    }

    @Transactional
    public ReservationResult reservePaymentAttempt(
            OrderSummaryDTO order,
            String userId,
            String customerEmail,
            String explicitIdempotencyKey,
            String currency
    ) {
        BigDecimal normalizedAmount = order.totalAmount().setScale(2, RoundingMode.HALF_UP);
        String normalizedCurrency = currency.trim().toUpperCase(Locale.ROOT);

        if (explicitIdempotencyKey != null && !explicitIdempotencyKey.isBlank()) {
            String trimmedKey = explicitIdempotencyKey.trim();
            Optional<PaymentTransaction> existingOpt =
                    paymentTransactionRepository.findByUserIdAndIdempotencyKey(userId, trimmedKey);
            if (existingOpt.isPresent()) {
                return resolveIdempotentReplay(existingOpt.get(), order.id());
            }
        }

        if (paymentTransactionRepository.existsByOrderIdAndStatus(order.id(), PaymentStatus.PAID)) {
            throw new PaymentAlreadyCompletedException(order.id());
        }

        if (explicitIdempotencyKey == null || explicitIdempotencyKey.isBlank()) {
            LocalDateTime cutoff = LocalDateTime.now().minusMinutes(sessionReuseWindowMinutes);
            Optional<PaymentTransaction> reusableSession = paymentTransactionRepository
                    .findFirstByOrderIdAndUserIdAndStatusAndGatewayPageUrlIsNotNullAndCreatedAtAfterOrderByCreatedAtDesc(
                            order.id(), userId, PaymentStatus.PENDING, cutoff
                    );
            if (reusableSession.isPresent()
                    && reusableSession.get().getAmount().compareTo(normalizedAmount) == 0
                    && reusableSession.get().getCurrency().equalsIgnoreCase(normalizedCurrency)) {
                return new ReservationResult(reusableSession.get(), true);
            }
        }

        String effectiveIdempotencyKey = (explicitIdempotencyKey != null && !explicitIdempotencyKey.isBlank())
                ? explicitIdempotencyKey.trim()
                : "auto-" + UUID.randomUUID();

        PaymentTransaction transaction = PaymentTransaction.builder()
                .orderId(order.id())
                .orderNumber(order.orderNumber())
                .userId(userId)
                .customerEmail(customerEmail != null && !customerEmail.isBlank() ? customerEmail.trim() : null)
                .tranId(generateTranId())
                .idempotencyKey(effectiveIdempotencyKey)
                .provider(PaymentProvider.SSLCOMMERZ)
                .status(PaymentStatus.INITIATED)
                .amount(normalizedAmount)
                .currency(normalizedCurrency)
                .callbackToken(generateCallbackToken())
                .build();

        PaymentTransaction saved = paymentTransactionRepository.saveAndFlush(transaction);
        return new ReservationResult(saved, false);
    }

    @Transactional(readOnly = true)
    public ReservationResult findExistingByIdempotencyKey(String userId, String idempotencyKey, Long orderId) {
        PaymentTransaction existing = paymentTransactionRepository
                .findByUserIdAndIdempotencyKey(userId, idempotencyKey.trim())
                .orElseThrow(() -> new IdempotencyConflictException("Concurrent payment initiation conflict"));
        return resolveIdempotentReplay(existing, orderId);
    }

    private ReservationResult resolveIdempotentReplay(PaymentTransaction existing, Long requestedOrderId) {
        if (!existing.getOrderId().equals(requestedOrderId)) {
            throw new IdempotencyConflictException(
                    "Idempotency key is already bound to a different order"
            );
        }
        if (existing.getStatus() == PaymentStatus.INITIATED) {
            throw new InvalidPaymentStateException(
                    "Payment initiation for this idempotency key is already in progress"
            );
        }
        return new ReservationResult(existing, true);
    }

    @Transactional
    public PaymentTransaction markSessionCreated(Long paymentId, String sessionKey, String gatewayPageUrl) {
        PaymentTransaction payment = paymentTransactionRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(String.valueOf(paymentId)));
        payment.setStatus(PaymentStatus.PENDING);
        payment.setGatewaySessionKey(sessionKey);
        payment.setGatewayPageUrl(gatewayPageUrl);
        payment.setGatewayStatus("SESSION_CREATED");
        return paymentTransactionRepository.saveAndFlush(payment);
    }

    @Transactional
    public void markInitiationFailed(Long paymentId, String reason) {
        paymentTransactionRepository.findById(paymentId).ifPresent(payment -> {
            if (payment.getStatus() == PaymentStatus.INITIATED) {
                payment.setStatus(PaymentStatus.FAILED);
                payment.setGatewayStatus("INIT_FAILED");
                payment.setFailureReason(truncate(reason, 500));
                paymentTransactionRepository.saveAndFlush(payment);
            }
        });
    }

    @Transactional
    public PaymentCallbackResult completeValidatedPayment(
            String tranId,
            SslCommerzValidationResponse validation
    ) {
        PaymentTransaction payment = paymentTransactionRepository.findByTranIdForUpdate(tranId)
                .orElseThrow(() -> new PaymentNotFoundException(tranId));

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
            throw new InvalidPaymentStateException(
                    "Cannot transition payment " + tranId + " to PAID from terminal status " + payment.getStatus()
            );
        }

        if (paymentTransactionRepository.existsByOrderIdAndStatus(payment.getOrderId(), PaymentStatus.PAID)) {
            throw new PaymentAlreadyCompletedException(payment.getOrderId());
        }

        payment.setStatus(PaymentStatus.PAID);
        payment.setPaidOrderId(payment.getOrderId());
        payment.setValId(validation.valId());
        payment.setBankTranId(validation.bankTranId());
        payment.setCardType(validation.cardType());
        payment.setCardBrand(validation.cardBrand());
        payment.setStoreAmount(parseOptionalDecimal(validation.storeAmount()));
        payment.setGatewayStatus(validation.status());
        payment.setFailureReason(null);
        payment.setValidatedAt(LocalDateTime.now());

        PaymentTransaction saved = paymentTransactionRepository.saveAndFlush(payment);
        outboxEventService.enqueuePaymentCompleted(saved);

        return new PaymentCallbackResult(
                saved.getTranId(),
                saved.getOrderId(),
                PaymentStatus.PAID,
                false,
                "Payment validated and completed"
        );
    }

    @Transactional
    public PaymentCallbackResult markPaymentFailed(String tranId, String gatewayStatus, String failureReason) {
        PaymentTransaction payment = paymentTransactionRepository.findByTranIdForUpdate(tranId)
                .orElseThrow(() -> new PaymentNotFoundException(tranId));

        if (payment.getStatus().isTerminal()) {
            return new PaymentCallbackResult(
                    payment.getTranId(),
                    payment.getOrderId(),
                    payment.getStatus(),
                    true,
                    "Payment already finalized in status " + payment.getStatus()
            );
        }

        payment.setStatus(PaymentStatus.FAILED);
        payment.setGatewayStatus(gatewayStatus != null && !gatewayStatus.isBlank() ? gatewayStatus : "FAILED");
        payment.setFailureReason(truncate(
                failureReason != null && !failureReason.isBlank() ? failureReason : "Payment failed at gateway",
                500
        ));

        PaymentTransaction saved = paymentTransactionRepository.saveAndFlush(payment);
        outboxEventService.enqueuePaymentFailed(saved);

        return new PaymentCallbackResult(
                saved.getTranId(),
                saved.getOrderId(),
                PaymentStatus.FAILED,
                false,
                "Payment marked as failed"
        );
    }

    @Transactional
    public PaymentCallbackResult markPaymentCancelled(String tranId, String failureReason) {
        PaymentTransaction payment = paymentTransactionRepository.findByTranIdForUpdate(tranId)
                .orElseThrow(() -> new PaymentNotFoundException(tranId));

        if (payment.getStatus().isTerminal()) {
            return new PaymentCallbackResult(
                    payment.getTranId(),
                    payment.getOrderId(),
                    payment.getStatus(),
                    true,
                    "Payment already finalized in status " + payment.getStatus()
            );
        }

        payment.setStatus(PaymentStatus.CANCELLED);
        payment.setGatewayStatus("CANCELLED");
        payment.setFailureReason(truncate(
                failureReason != null && !failureReason.isBlank() ? failureReason : "Payment cancelled by customer",
                500
        ));

        PaymentTransaction saved = paymentTransactionRepository.saveAndFlush(payment);
        outboxEventService.enqueuePaymentCancelled(saved);

        return new PaymentCallbackResult(
                saved.getTranId(),
                saved.getOrderId(),
                PaymentStatus.CANCELLED,
                false,
                "Payment marked as cancelled"
        );
    }

    @Transactional(readOnly = true)
    public PaymentTransaction getByTranId(String tranId) {
        return paymentTransactionRepository.findByTranId(tranId)
                .orElseThrow(() -> new PaymentNotFoundException(tranId));
    }

    @Transactional(readOnly = true)
    public List<PaymentTransaction> findByOrderId(Long orderId) {
        return paymentTransactionRepository.findByOrderIdOrderByCreatedAtDesc(orderId);
    }

    @Transactional(readOnly = true)
    public List<PaymentTransaction> findByOrderIdAndUserId(Long orderId, String userId) {
        return paymentTransactionRepository.findByOrderIdAndUserIdOrderByCreatedAtDesc(orderId, userId);
    }

    @Transactional(readOnly = true)
    public List<PaymentTransaction> findByUserId(String userId) {
        return paymentTransactionRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    private String generateTranId() {
        String hex = UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
        // SSLCommerz enforces a 30-character maximum on tran_id.
        return "QMP" + hex.substring(0, 22);
    }

    private String generateCallbackToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private BigDecimal parseOptionalDecimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
