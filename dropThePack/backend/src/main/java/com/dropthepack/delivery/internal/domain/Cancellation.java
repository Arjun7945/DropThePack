package com.dropthepack.delivery.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "cancellation")
public class Cancellation {

    public enum Kind { SENDER_CANCEL, SENDER_CHANGE_DP, DP_STANDARD, DP_LATE, DP_EMERGENCY, SYSTEM_EXPIRY, RETURN_RELEASE }

    public enum Status { APPROVED, PENDING_REVIEW, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Column(name = "segment_id")
    private UUID segmentId;

    @Column(name = "requested_by")
    private UUID requestedBy;

    @Column(name = "actor_role", nullable = false)
    private String actorRole;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "reason_code", nullable = false)
    private String reasonCode;

    @Column(name = "reason_text")
    private String reasonText;

    @Column(name = "minutes_before_due")
    private Integer minutesBeforeDue;

    @Column(name = "custody_held", nullable = false)
    private boolean custodyHeld;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(columnDefinition = "geography(Point,4326)")
    private Point location;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "penalty_points", nullable = false)
    private int penaltyPoints;

    @Column(name = "fee_paise", nullable = false)
    private long feePaise;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Cancellation() {}

    public Cancellation(UUID shipmentId, UUID segmentId, UUID requestedBy, String actorRole, Kind kind, String reasonCode,
                        String reasonText, Integer minutesBeforeDue, boolean custodyHeld, Point location, Status status,
                        int penaltyPoints, long feePaise) {
        this.shipmentId = shipmentId;
        this.segmentId = segmentId;
        this.requestedBy = requestedBy;
        this.actorRole = actorRole;
        this.kind = kind;
        this.reasonCode = reasonCode;
        this.reasonText = reasonText;
        this.minutesBeforeDue = minutesBeforeDue;
        this.custodyHeld = custodyHeld;
        this.location = location;
        this.status = status;
        this.penaltyPoints = penaltyPoints;
        this.feePaise = feePaise;
    }

    public void review(UUID staffId, boolean emergencyConfirmed, int penaltyIfNot, Instant at) {
        this.reviewedBy = staffId;
        this.reviewedAt = at;
        if (emergencyConfirmed) {
            this.kind = Kind.DP_EMERGENCY;
            this.penaltyPoints = 0;
            this.status = Status.APPROVED;
        } else {
            this.penaltyPoints = penaltyIfNot;
            this.status = Status.REJECTED;
        }
    }

    public UUID getId() { return id; }
    public UUID getShipmentId() { return shipmentId; }
    public UUID getSegmentId() { return segmentId; }
    public UUID getRequestedBy() { return requestedBy; }
    public String getActorRole() { return actorRole; }
    public Kind getKind() { return kind; }
    public String getReasonCode() { return reasonCode; }
    public String getReasonText() { return reasonText; }
    public Integer getMinutesBeforeDue() { return minutesBeforeDue; }
    public boolean isCustodyHeld() { return custodyHeld; }
    public Status getStatus() { return status; }
    public int getPenaltyPoints() { return penaltyPoints; }
    public long getFeePaise() { return feePaise; }
    public Instant getCreatedAt() { return createdAt; }
}
