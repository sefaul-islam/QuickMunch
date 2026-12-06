package org.example.delivery_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.example.delivery_service.enums.RiderStatus;
import org.example.delivery_service.enums.VehicleType;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "riders",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_rider_user_id", columnNames = "user_id")
        },
        indexes = {
                @Index(name = "idx_rider_status", columnList = "status")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Rider {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 255)
    private String userId;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(name = "phone_number", nullable = false, length = 30)
    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type", nullable = false, length = 30)
    private VehicleType vehicleType;

    @Column(name = "vehicle_plate_number", length = 40)
    private String vehiclePlateNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private RiderStatus status = RiderStatus.OFFLINE;

    @Column(name = "is_verified", nullable = false)
    @Builder.Default
    private boolean verified = true;

    @Column(name = "current_latitude", precision = 10, scale = 7)
    private BigDecimal currentLatitude;

    @Column(name = "current_longitude", precision = 10, scale = 7)
    private BigDecimal currentLongitude;

    @Column(name = "current_heading")
    private Double currentHeading;

    @Column(name = "current_speed_kmh")
    private Double currentSpeedKmh;

    @Column(name = "last_location_at")
    private LocalDateTime lastLocationAt;

    @Column(name = "total_deliveries", nullable = false)
    @Builder.Default
    private int totalDeliveries = 0;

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
