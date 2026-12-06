package org.example.delivery_service.repository;

import jakarta.persistence.LockModeType;
import org.example.delivery_service.entity.Delivery;
import org.example.delivery_service.enums.DeliveryStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    @EntityGraph(attributePaths = "rider")
    Optional<Delivery> findWithRiderById(Long id);

    @EntityGraph(attributePaths = "rider")
    Optional<Delivery> findWithRiderByOrderId(Long orderId);

    @EntityGraph(attributePaths = "rider")
    Optional<Delivery> findWithRiderByOrderNumber(String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "rider")
    @Query("SELECT d FROM Delivery d WHERE d.id = :id")
    Optional<Delivery> findWithRiderByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "rider")
    @Query("SELECT d FROM Delivery d WHERE d.orderId = :orderId")
    Optional<Delivery> findWithRiderByOrderIdForUpdate(@Param("orderId") Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "rider")
    @Query("SELECT d FROM Delivery d WHERE d.orderNumber = :orderNumber")
    Optional<Delivery> findWithRiderByOrderNumberForUpdate(@Param("orderNumber") String orderNumber);

    @EntityGraph(attributePaths = "rider")
    List<Delivery> findByStatusOrderByCreatedAtAsc(DeliveryStatus status);

    @EntityGraph(attributePaths = "rider")
    List<Delivery> findByRiderIdOrderByCreatedAtDesc(Long riderId);

    @EntityGraph(attributePaths = "rider")
    Optional<Delivery> findFirstByRiderIdAndStatusInOrderByAssignedAtDesc(
            Long riderId,
            Collection<DeliveryStatus> statuses
    );
}
