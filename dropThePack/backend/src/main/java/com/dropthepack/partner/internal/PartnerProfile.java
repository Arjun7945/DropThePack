package com.dropthepack.partner.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "partner_profile")
class PartnerProfile {

    enum ApprovalStatus { PENDING, APPROVED, SUSPENDED, REJECTED }

    enum Mode { WALK, BICYCLE, MOTORBIKE, CAR, BUS, TRAIN, OTHER }

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false)
    private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_mode", nullable = false)
    private Mode defaultMode;

    @Column(name = "max_weight_g", nullable = false)
    private int maxWeightG;

    @Column(name = "max_length_mm", nullable = false)
    private int maxLengthMm;

    @Column(name = "max_width_mm", nullable = false)
    private int maxWidthMm;

    @Column(name = "max_height_mm", nullable = false)
    private int maxHeightMm;

    @Column(name = "max_parcels", nullable = false)
    private short maxParcels = 1;

    @Column(name = "handling_limits")
    private String handlingLimits;

    @Column(name = "rating_avg", nullable = false, precision = 3, scale = 2)
    private BigDecimal ratingAvg = BigDecimal.ZERO.setScale(2);

    @Column(name = "rating_count", nullable = false)
    private int ratingCount;

    @Column(name = "reliability_points", nullable = false)
    private int reliabilityPoints = 100;

    @Column(name = "completed_legs", nullable = false)
    private int completedLegs;

    @Column(name = "cancellation_count", nullable = false)
    private int cancellationCount;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private long version;

    protected PartnerProfile() {}

    PartnerProfile(UUID userId) {
        this.userId = userId;
    }

    void setCapacity(Mode mode, int maxWeightG, int maxLengthMm, int maxWidthMm, int maxHeightMm, int maxParcels,
                     String handlingLimits) {
        this.defaultMode = mode;
        this.maxWeightG = maxWeightG;
        this.maxLengthMm = maxLengthMm;
        this.maxWidthMm = maxWidthMm;
        this.maxHeightMm = maxHeightMm;
        this.maxParcels = (short) maxParcels;
        this.handlingLimits = handlingLimits;
        this.updatedAt = Instant.now();
    }

    void approve(Instant at) {
        this.approvalStatus = ApprovalStatus.APPROVED;
        this.approvedAt = at;
        this.updatedAt = at;
    }

    void setApprovalStatus(ApprovalStatus status) {
        this.approvalStatus = status;
        this.updatedAt = Instant.now();
    }

    void addRating(int stars) {
        BigDecimal total = ratingAvg.multiply(BigDecimal.valueOf(ratingCount)).add(BigDecimal.valueOf(stars));
        ratingCount++;
        ratingAvg = total.divide(BigDecimal.valueOf(ratingCount), 2, RoundingMode.HALF_UP);
        updatedAt = Instant.now();
    }

    void adjust(int delta, boolean cancellation, boolean completedLeg) {
        reliabilityPoints = Math.max(0, reliabilityPoints + delta);
        if (cancellation) {
            cancellationCount++;
        }
        if (completedLeg) {
            completedLegs++;
        }
        updatedAt = Instant.now();
    }

    UUID getUserId() { return userId; }
    ApprovalStatus getApprovalStatus() { return approvalStatus; }
    Mode getDefaultMode() { return defaultMode; }
    int getMaxWeightG() { return maxWeightG; }
    int getMaxLengthMm() { return maxLengthMm; }
    int getMaxWidthMm() { return maxWidthMm; }
    int getMaxHeightMm() { return maxHeightMm; }
    int getMaxParcels() { return maxParcels; }
    String getHandlingLimits() { return handlingLimits; }
    BigDecimal getRatingAvg() { return ratingAvg; }
    int getRatingCount() { return ratingCount; }
    int getReliabilityPoints() { return reliabilityPoints; }
    int getCompletedLegs() { return completedLegs; }
    int getCancellationCount() { return cancellationCount; }
}
