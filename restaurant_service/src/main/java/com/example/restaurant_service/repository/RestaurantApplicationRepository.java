package com.example.restaurant_service.repository;

import com.example.restaurant_service.entity.RestaurantApplication;
import com.example.restaurant_service.enums.ApplicationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RestaurantApplicationRepository extends JpaRepository<RestaurantApplication, Long> {

    Optional<RestaurantApplication> findTopByApplicantIdOrderByCreatedAtDesc(String applicantId);

    boolean existsByApplicantIdAndStatusIn(String applicantId, Collection<ApplicationStatus> statuses);

    Page<RestaurantApplication> findAllByStatus(ApplicationStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM RestaurantApplication a WHERE a.id = :id")
    Optional<RestaurantApplication> findByIdForUpdate(@Param("id") Long id);

    List<RestaurantApplication> findTop50ByStatusAndRoleAssignedFalseOrderByReviewedAtAsc(ApplicationStatus status);
}
