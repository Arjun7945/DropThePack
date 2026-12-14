package com.dropthepack.delivery.internal.domain;

import com.dropthepack.shared.web.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

/**
 * A custody checkpoint. {@code boundarySeq} is 0 for the pickup and otherwise the seq of the leg
 * that hands the parcel on, so boundaries stay ordered when replacement legs are inserted.
 */
@Entity
@Table(name = "handover")
public class Handover {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HandoverType type;

    @Column(name = "boundary_seq", nullable = false)
    private short boundarySeq;

    @Column(name = "from_segment_id")
    private UUID fromSegmentId;

    @Column(name = "to_segment_id")
    private UUID toSegmentId;

    @Column(name = "giver_user_id")
    private UUID giverUserId;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point,4326)")
    private Point point;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HandoverStatus status = HandoverStatus.SCHEDULED;

    @Column(name = "code_enc")
    private byte[] codeEnc;

    @Column(name = "code_hash", columnDefinition = "bpchar(64)")
    private String codeHash;

    @Column(name = "code_issued_at")
    private Instant codeIssuedAt;

    @Column(name = "code_expires_at")
    private Instant codeExpiresAt;

    @Column(name = "code_attempts", nullable = false)
    private short codeAttempts;

    @Column(name = "otp_sends", nullable = false)
    private short otpSends;

    @Column(name = "delivery_attempts", nullable = false)
    private short deliveryAttempts;

    @Enumerated(EnumType.STRING)
    private PackageCondition condition;

    @Column(name = "condition_notes")
    private String conditionNotes;

    @Column(name = "giver_confirmed_at")
    private Instant giverConfirmedAt;

    @Column(name = "taker_confirmed_at")
    private Instant takerConfirmedAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Version
    private long version;

    protected Handover() {}

    public Handover(UUID shipmentId, HandoverType type, int boundarySeq, UUID fromSegmentId, UUID toSegmentId,
                    UUID giverUserId, Point point, Instant scheduledAt) {
        this.shipmentId = shipmentId;
        this.type = type;
        this.boundarySeq = (short) boundarySeq;
        this.fromSegmentId = fromSegmentId;
        this.toSegmentId = toSegmentId;
        this.giverUserId = giverUserId;
        this.point = point;
        this.scheduledAt = scheduledAt;
    }

    private void require(HandoverStatus expected, String action) {
        if (status != expected) {
            throw ApiException.invalidState("Cannot " + action + " now: the handover is " + status);
        }
    }

    /** Pickup and relay: a code the giver shows and the taker types. Stored encrypted so the giver can see it again. */
    public void issueCode(byte[] codeEnc, String codeHash, Instant now, Instant expiresAt) {
        if (status.isDone() || status == HandoverStatus.SUPERSEDED) {
            throw ApiException.invalidState("This handover is closed");
        }
        if (status == HandoverStatus.CODE_VERIFIED || status == HandoverStatus.CONDITION_RECORDED) {
            throw ApiException.invalidState("The code was already verified");
        }
        this.codeEnc = codeEnc;
        this.codeHash = codeHash;
        this.codeIssuedAt = now;
        this.codeExpiresAt = expiresAt;
        this.codeAttempts = 0;
        this.status = HandoverStatus.CODE_ISSUED;
    }

    /** Counts a wrong code; the handover locks after {@code maxAttempts}. */
    public void failedAttempt(int maxAttempts) {
        this.codeAttempts++;
        if (codeAttempts >= maxAttempts) {
            this.status = HandoverStatus.LOCKED;
        }
    }

    public void codeVerified(Instant at) {
        this.status = HandoverStatus.CODE_VERIFIED;
        this.verifiedAt = at;
    }

    public void recordCondition(PackageCondition condition, String notes) {
        require(HandoverStatus.CODE_VERIFIED, "record the condition");
        this.condition = condition;
        this.conditionNotes = notes;
        this.status = HandoverStatus.CONDITION_RECORDED;
    }

    public void giverConfirms(Instant at) {
        if (giverConfirmedAt == null) {
            giverConfirmedAt = at;
        }
    }

    public void takerConfirms(Instant at) {
        if (takerConfirmedAt == null) {
            takerConfirmedAt = at;
        }
    }

    public void complete(Instant at) {
        require(HandoverStatus.CONDITION_RECORDED, "complete");
        this.status = condition == PackageCondition.GOOD ? HandoverStatus.COMPLETED : HandoverStatus.COMPLETED_WITH_ISSUE;
        this.completedAt = at;
        this.codeEnc = null;
    }

    // ------------------------------------------------------------------ final delivery

    public void closingPhotoTaken() {
        if (status != HandoverStatus.SCHEDULED && status != HandoverStatus.PHOTO_CAPTURED) {
            throw ApiException.invalidState("Cannot take the closing photo now: the handover is " + status);
        }
        this.status = HandoverStatus.PHOTO_CAPTURED;
    }

    public void otpSent(String otpHash, Instant now, Instant expiresAt) {
        if (status != HandoverStatus.PHOTO_CAPTURED && status != HandoverStatus.OTP_SENT) {
            throw ApiException.invalidState("Take the closing photo first");
        }
        this.codeHash = otpHash;
        this.codeIssuedAt = now;
        this.codeExpiresAt = expiresAt;
        this.codeAttempts = 0;
        this.otpSends++;
        this.status = HandoverStatus.OTP_SENT;
    }

    public void delivered(Instant at) {
        require(HandoverStatus.OTP_SENT, "close the delivery");
        this.status = HandoverStatus.COMPLETED;
        this.verifiedAt = at;
        this.completedAt = at;
        this.condition = PackageCondition.GOOD;
        this.codeHash = null;
    }

    public void attemptFailed() {
        this.deliveryAttempts++;
        this.status = HandoverStatus.SCHEDULED;
        this.codeHash = null;
        this.codeExpiresAt = null;
        this.otpSends = 0;
    }

    public void supersede() {
        if (!status.isDone()) {
            this.status = HandoverStatus.SUPERSEDED;
            this.codeEnc = null;
            this.codeHash = null;
        }
    }

    // ------------------------------------------------------------------ re-wiring after replacements

    public void rewire(Integer boundarySeq, UUID fromSegmentId, UUID toSegmentId, UUID giverUserId, Point point) {
        if (boundarySeq != null) {
            this.boundarySeq = boundarySeq.shortValue();
        }
        if (fromSegmentId != null) {
            this.fromSegmentId = fromSegmentId;
        }
        if (toSegmentId != null) {
            this.toSegmentId = toSegmentId;
        }
        if (giverUserId != null) {
            this.giverUserId = giverUserId;
        }
        if (point != null) {
            this.point = point;
        }
    }

    public void reschedule(Instant at) { this.scheduledAt = at; }

    // ------------------------------------------------------------------ getters

    public UUID getId() { return id; }
    public UUID getShipmentId() { return shipmentId; }
    public HandoverType getType() { return type; }
    public int getBoundarySeq() { return boundarySeq; }
    public UUID getFromSegmentId() { return fromSegmentId; }
    public UUID getToSegmentId() { return toSegmentId; }
    public UUID getGiverUserId() { return giverUserId; }
    public Point getPoint() { return point; }
    public Instant getScheduledAt() { return scheduledAt; }
    public HandoverStatus getStatus() { return status; }
    public byte[] getCodeEnc() { return codeEnc; }
    public String getCodeHash() { return codeHash; }
    public Instant getCodeExpiresAt() { return codeExpiresAt; }
    public int getCodeAttempts() { return codeAttempts; }
    public int getOtpSends() { return otpSends; }
    public int getDeliveryAttempts() { return deliveryAttempts; }
    public PackageCondition getCondition() { return condition; }
    public String getConditionNotes() { return conditionNotes; }
    public Instant getGiverConfirmedAt() { return giverConfirmedAt; }
    public Instant getTakerConfirmedAt() { return takerConfirmedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
