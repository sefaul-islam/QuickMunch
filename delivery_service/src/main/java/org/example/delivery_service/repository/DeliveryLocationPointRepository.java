package org.example.delivery_service.repository;

import org.example.delivery_service.entity.DeliveryLocationPoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeliveryLocationPointRepository extends JpaRepository<DeliveryLocationPoint, Long> {

    List<DeliveryLocationPoint> findTop200ByDeliveryIdOrderByRecordedAtAsc(Long deliveryId);
}
