package com.example.restaurant_service.entity;

import com.example.restaurant_service.enums.ApplicationStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "restaurant_applications",
        indexes = {
                @Index(name = "idx_rest_app_applicant_id", columnList = "applicant_id"),
                @Index(name = "idx_rest_app_status", columnList = "status"),
                @Index(name = "idx_rest_app_created_at", columnList = "created_at")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_rest_app_restaurant_id", columnNames = "restaurant_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestaurantApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "applicant_id", nullable = false)
    private String applicantId;

    @Column(name = "restaurant_name", nullable = false, length = 100)
    private String restaurantName;

    @Column(length = 500)
    private String description;

    @Column(nullable = false, length = 255)
    private String address;

    @Column(precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "contact_number", nullable = false, length = 20)
    private String contactNumber;

    @Column(nullable = false, length = 150)
    private String email;

    @Column(name = "cuisine_type", nullable = false, length = 80)
    private String cuisineType;

    @Column(name = "logo_object_key", length = 512)
    private String logoObjectKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ApplicationStatus status = ApplicationStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "restaurant_id", unique = true)
    private Long restaurantId;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "role_assigned", nullable = false)
    @Builder.Default
    private Boolean roleAssigned = false;

    @Column(name = "role_assignment_attempts", nullable = false)
    @Builder.Default
    private Integer roleAssignmentAttempts = 0;

    @Column(name = "role_assignment_error", length = 500)
    private String roleAssignmentError;

    @Version
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
