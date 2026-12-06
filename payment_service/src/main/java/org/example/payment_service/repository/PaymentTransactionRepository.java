package org.example.payment_service.repository;

import jakarta.persistence.LockModeType;
import org.example.payment_service.entity.PaymentTransaction;
import org.example.payment_service.enums.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    Optional<PaymentTransaction> findByTranId(String tranId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentTransaction p WHERE p.tranId = :tranId")
    Optional<PaymentTransaction> findByTranIdForUpdate(@Param("tranId") String tranId);

    Optional<PaymentTransaction> findByUserIdAndIdempotencyKey(String userId, String idempotencyKey);

    boolean existsByOrderIdAndStatus(Long orderId, PaymentStatus status);

    Optional<PaymentTransaction> findFirstByOrderIdAndUserIdAndStatusAndGatewayPageUrlIsNotNullAndCreatedAtAfterOrderByCreatedAtDesc(
            Long orderId,
            String userId,
            PaymentStatus status,
            LocalDateTime createdAfter
    );

    List<PaymentTransaction> findByOrderIdOrderByCreatedAtDesc(Long orderId);

    List<PaymentTransaction> findByOrderIdAndUserIdOrderByCreatedAtDesc(Long orderId, String userId);

    List<PaymentTransaction> findByUserIdOrderByCreatedAtDesc(String userId);
}
