package org.example.payment_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.payment_service.enums.PaymentProvider;
import org.example.payment_service.enums.PaymentStatus;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "payment_transactions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_payment_tran_id", columnNames = "tran_id"),
                @UniqueConstraint(name = "uk_payment_user_idempotency_key", columnNames = {"user_id", "idempotency_key"}),
                @UniqueConstraint(name = "uk_payment_paid_order_id", columnNames = "paid_order_id"),
                @UniqueConstraint(name = "uk_payment_val_id", columnNames = "val_id")
        },
        indexes = {
                @Index(name = "idx_payment_order_id", columnList = "order_id"),
                @Index(name = "idx_payment_user_id", columnList = "user_id"),
                @Index(name = "idx_payment_status", columnList = "status"),
                @Index(name = "idx_payment_order_status", columnList = "order_id, status")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_number", nullable = false, length = 64)
    private String orderNumber;

    @Column(name = "user_id", nullable = false, length = 255)
    private String userId;

    @Column(name = "customer_email", length = 255)
    private String customerEmail;

    @Column(name = "paid_order_id")
    private Long paidOrderId;

    @Column(name = "tran_id", nullable = false, length = 64)
    private String tranId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 30)
    private PaymentProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 10)
    private String currency;

    @Column(name = "gateway_session_key", length = 255)
    private String gatewaySessionKey;

    @Column(name = "gateway_page_url", length = 1000)
    private String gatewayPageUrl;

    @Column(name = "callback_token", nullable = false, length = 128)
    private String callbackToken;

    @Column(name = "val_id", length = 128)
    private String valId;

    @Column(name = "bank_tran_id", length = 128)
    private String bankTranId;

    @Column(name = "card_type", length = 100)
    private String cardType;

    @Column(name = "card_brand", length = 60)
    private String cardBrand;

    @Column(name = "store_amount", precision = 12, scale = 2)
    private BigDecimal storeAmount;

    @Column(name = "gateway_status", length = 40)
    private String gatewayStatus;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "validated_at")
    private LocalDateTime validatedAt;

    @Version
    @Column(name = "version")
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
