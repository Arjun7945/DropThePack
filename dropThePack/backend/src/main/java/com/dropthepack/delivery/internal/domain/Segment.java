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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

/**
 * One leg of the relay chain. Positions in the chain ({@code seq}) are spaced by {@link #SEQ_STEP}
 * so a replacement leg can be inserted between two legs without renumbering.
 */
@Entity
@Table(name = "segment")
public class Segment {

    public static final int SEQ_STEP = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Column(nullable = false)
    private short seq;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SegmentStatus status = SegmentStatus.OPEN;

    @Column(name = "partner_id")
    private UUID partnerId;

    @Column(name = "journey_id")
    private UUID journeyId;

    @Column(name = "vehicle_id")
    private UUID vehicleId;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(name = "start_point", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point startPoint;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(name = "end_point", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point endPoint;

    @Column(name = "start_label")
    private String startLabel;

    @Column(name = "end_label")
    private String endLabel;

    @Column(name = "start_fraction", nullable = false, precision = 6, scale = 5)
    private BigDecimal startFraction;

    @Column(name = "end_fraction", nullable = false, precision = 6, scale = 5)
    private BigDecimal endFraction;

    @Column(name = "fixed_end", nullable = false)
    private boolean fixedEnd;

    @Column(name = "is_final", nullable = false)
    private boolean isFinal;

    @Column(name = "is_replacement", nullable = false)
    private boolean isReplacement;

    @Column(name = "replaces_segment_id")
    private UUID replacesSegmentId;

    @Column(name = "distance_m")
    private Integer distanceM;

    @Column(name = "est_duration_s")
    private Integer estDurationS;

    /** The road the partner takes, as an encoded polyline; null while only an estimate is known. */
    @Column(name = "route_polyline")
    private String routePolyline;

    /** How long the partner says they need from receiving the parcel to their destination. */
    @Column(name = "partner_travel_s")
    private Integer partnerTravelS;

    /** Latest arrival estimate from the partner's live position, while they carry the parcel. */
    @Column(name = "live_eta_at")
    private Instant liveEtaAt;

    @Column(name = "planned_start_at")
    private Instant plannedStartAt;

    @Column(name = "planned_end_at")
    private Instant plannedEndAt;

    @Column(name = "actual_start_at")
    private Instant actualStartAt;

    @Column(name = "actual_end_at")
    private Instant actualEndAt;

    @Column(name = "earning_paise", nullable = false)
    private long earningPaise;

    @Column(name = "bonus_paise", nullable = false)
    private long bonusPaise;

    @Column(name = "boost_level", nullable = false)
    private short boostLevel;

    @Column(name = "late_reported", nullable = false)
    private boolean lateReported;

    @Column(name = "reserved_at")
    private Instant reservedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private long version;

    protected Segment() {}

    /** An open leg from {@code start} to {@code end}. */
    public static Segment open(UUID shipmentId, int seq, Point start, String startLabel, double startFraction,
                               Point end, String endLabel, double endFraction, boolean fixedEnd) {
        Segment s = new Segment();
        s.shipmentId = shipmentId;
        s.seq = (short) seq;
        s.startPoint = start;
        s.startLabel = startLabel;
        s.startFraction = fraction(startFraction);
        s.endPoint = end;
        s.endLabel = endLabel;
        s.endFraction = fraction(endFraction);
        s.fixedEnd = fixedEnd;
        if (s.endFraction.compareTo(s.startFraction) <= 0) {
            throw new IllegalArgumentException("A leg must move towards the receiver");
        }
        return s;
    }

    public static BigDecimal fraction(double f) {
        return BigDecimal.valueOf(Math.max(0, Math.min(1, f))).setScale(5, RoundingMode.HALF_UP);
    }

    private void touch() { this.updatedAt = Instant.now(); }

    private void require(SegmentStatus expected, String action) {
        if (status != expected) {
            throw ApiException.invalidState("Cannot " + action + " a leg that is " + status);
        }
    }

    // ------------------------------------------------------------------ transitions

    public void reserve(UUID partnerId, UUID journeyId, UUID vehicleId, Point end, String endLabel, double endFraction,
                        boolean isFinal, int distanceM, int estDurationS, Instant plannedStart, Instant plannedEnd,
                        long earningPaise, Instant now) {
        require(SegmentStatus.OPEN, "reserve");
        this.partnerId = partnerId;
        this.journeyId = journeyId;
        this.vehicleId = vehicleId;
        this.endPoint = end;
        this.endLabel = endLabel;
        this.endFraction = fraction(endFraction);
        this.isFinal = isFinal;
        this.distanceM = distanceM;
        this.estDurationS = estDurationS;
        this.plannedStartAt = plannedStart;
        this.plannedEndAt = plannedEnd;
        this.earningPaise = earningPaise;
        this.reservedAt = now;
        this.status = SegmentStatus.RESERVED;
        touch();
    }

    public void confirm() {
        require(SegmentStatus.RESERVED, "confirm");
        this.status = SegmentStatus.CONFIRMED;
        touch();
    }

    public void takeCustody(Instant at) {
        require(SegmentStatus.CONFIRMED, "start");
        this.status = SegmentStatus.IN_CUSTODY;
        this.actualStartAt = at;
        touch();
    }

    public void complete(Instant at) {
        if (status != SegmentStatus.IN_CUSTODY && status != SegmentStatus.HANDOFF_PENDING) {
            throw ApiException.invalidState("Cannot complete a leg that is " + status);
        }
        this.status = status == SegmentStatus.HANDOFF_PENDING ? SegmentStatus.REPLACED : SegmentStatus.COMPLETED;
        this.actualEndAt = at;
        touch();
    }

    /** The partner gives the leg up before holding the parcel. */
    public void release() {
        if (status != SegmentStatus.RESERVED && status != SegmentStatus.CONFIRMED) {
            throw ApiException.invalidState("Cannot release a leg that is " + status);
        }
        this.status = SegmentStatus.RELEASED;
        touch();
    }

    /** The partner holds the parcel but cannot continue: they keep custody until a verified handover. */
    public void handoffPending(Point meetPoint, String meetLabel, double meetFraction, long reducedEarning) {
        require(SegmentStatus.IN_CUSTODY, "hand off");
        this.status = SegmentStatus.HANDOFF_PENDING;
        this.endPoint = meetPoint;
        this.endLabel = meetLabel;
        this.endFraction = fraction(Math.max(meetFraction, startFraction.doubleValue() + 0.00001));
        this.earningPaise = reducedEarning;
        this.isFinal = false;
        this.routePolyline = null; // it ends somewhere else now; RoadRoutes finds the new one
        this.partnerTravelS = null;
        this.liveEtaAt = null;
        touch();
    }

    public void voidOpen() {
        require(SegmentStatus.OPEN, "void");
        this.status = SegmentStatus.VOID;
        touch();
    }

    public void markReplacement(UUID replacesId, long earningPaise, long bonusPaise, boolean isFinal) {
        this.isReplacement = true;
        this.replacesSegmentId = replacesId;
        this.earningPaise = earningPaise;
        this.bonusPaise = bonusPaise;
        this.isFinal = isFinal;
    }

    public void boost(long bonusPaise, int level) {
        this.bonusPaise = bonusPaise;
        this.boostLevel = (short) level;
        touch();
    }

    public void schedule(Instant start, Instant end) {
        this.plannedStartAt = start;
        this.plannedEndAt = end;
        touch();
    }

    public void setRoute(String encodedPolyline) { this.routePolyline = encodedPolyline; }

    public void setPartnerTravel(Duration travel) {
        this.partnerTravelS = (int) Math.max(60, travel.toSeconds());
        touch();
    }

    public void setLiveEta(Instant eta) { this.liveEtaAt = eta; touch(); }

    /** When the partner expects to arrive, by their own account; null when they were not asked. */
    public Instant getPartnerArrivalAt() {
        return partnerTravelS == null || plannedStartAt == null ? null : plannedStartAt.plusSeconds(partnerTravelS);
    }

    public String getRoutePolyline() { return routePolyline; }
    public Integer getPartnerTravelS() { return partnerTravelS; }
    public Instant getLiveEtaAt() { return liveEtaAt; }

    public void setEarning(long earningPaise) { this.earningPaise = earningPaise; }
    public void markLate() { this.lateReported = true; touch(); }
    public boolean isLateReported() { return lateReported; }
    public void setFinal(boolean isFinal) { this.isFinal = isFinal; }

    // ------------------------------------------------------------------ getters

    public UUID getId() { return id; }
    public UUID getShipmentId() { return shipmentId; }
    public int getSeq() { return seq; }
    public SegmentStatus getStatus() { return status; }
    public UUID getPartnerId() { return partnerId; }
    public UUID getJourneyId() { return journeyId; }
    public UUID getVehicleId() { return vehicleId; }
    public Point getStartPoint() { return startPoint; }
    public Point getEndPoint() { return endPoint; }
    public String getStartLabel() { return startLabel; }
    public String getEndLabel() { return endLabel; }
    public double getStartFraction() { return startFraction.doubleValue(); }
    public double getEndFraction() { return endFraction.doubleValue(); }
    public boolean isFixedEnd() { return fixedEnd; }
    public boolean isFinal() { return isFinal; }
    public boolean isReplacement() { return isReplacement; }
    public UUID getReplacesSegmentId() { return replacesSegmentId; }
    public int getDistanceM() { return distanceM == null ? 0 : distanceM; }
    public int getEstDurationS() { return estDurationS == null ? 0 : estDurationS; }
    public Instant getPlannedStartAt() { return plannedStartAt; }
    public Instant getPlannedEndAt() { return plannedEndAt; }
    public Instant getActualStartAt() { return actualStartAt; }
    public Instant getActualEndAt() { return actualEndAt; }
    public long getEarningPaise() { return earningPaise; }
    public long getBonusPaise() { return bonusPaise; }
    public int getBoostLevel() { return boostLevel; }
    public Instant getReservedAt() { return reservedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public long getVersion() { return version; }
}
