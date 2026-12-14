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
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;

/**
 * The shipment aggregate root. Every status change goes through a method here that enforces
 * the state machine in section 5.1 of the architecture document.
 */
@Entity
@Table(name = "shipment")
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "public_code", nullable = false, unique = true)
    private String publicCode;

    @Column(name = "sender_id", nullable = false)
    private UUID senderId;

    @Column(nullable = false)
    private String type = "FORWARD";

    @Column(name = "parent_shipment_id")
    private UUID parentShipmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ShipmentStatus status = ShipmentStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "speed_tier", nullable = false)
    private SpeedTier speedTier;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(name = "pickup_point", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point pickupPoint;

    @Column(name = "pickup_address_enc", nullable = false)
    private byte[] pickupAddressEnc;

    @Column(name = "pickup_label")
    private String pickupLabel;

    @Column(name = "pickup_contact_name", nullable = false)
    private String pickupContactName;

    @Column(name = "pickup_contact_phone_enc", nullable = false)
    private byte[] pickupContactPhoneEnc;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(name = "drop_point", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point dropPoint;

    @Column(name = "drop_address_enc", nullable = false)
    private byte[] dropAddressEnc;

    @Column(name = "drop_label")
    private String dropLabel;

    @Column(name = "receiver_name_enc", nullable = false)
    private byte[] receiverNameEnc;

    @Column(name = "receiver_phone_enc", nullable = false)
    private byte[] receiverPhoneEnc;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(columnDefinition = "geography(LineString,4326)")
    private LineString route;

    @Column(name = "route_distance_m")
    private Integer routeDistanceM;

    @Column(name = "route_duration_s")
    private Integer routeDurationS;

    @Column(name = "preferred_pickup_at", nullable = false)
    private Instant preferredPickupAt;

    @Column(name = "deliver_by", nullable = false)
    private Instant deliverBy;

    @Column(name = "match_deadline")
    private Instant matchDeadline;

    @Column(name = "payment_due_by")
    private Instant paymentDueBy;

    @Column(name = "delivery_charge_paise")
    private Long deliveryChargePaise;

    @Column(name = "platform_fee_paise")
    private Long platformFeePaise;

    @Column(name = "total_price_paise")
    private Long totalPricePaise;

    @Column(name = "price_breakdown", columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String priceBreakdown;

    @Column(nullable = false)
    private boolean prepaid;

    @Column(name = "initial_custodian_id")
    private UUID initialCustodianId;

    @Column(name = "needs_replacement", nullable = false)
    private boolean needsReplacement;

    @Column(name = "tracking_token_hash", columnDefinition = "bpchar(64)")
    private String trackingTokenHash;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private long version;

    protected Shipment() {}

    public Shipment(String publicCode, UUID senderId, SpeedTier speedTier) {
        this.publicCode = publicCode;
        this.senderId = senderId;
        this.speedTier = speedTier;
    }

    // ------------------------------------------------------------------ state machine

    private void require(Set<ShipmentStatus> allowed, String action) {
        if (!allowed.contains(status)) {
            throw ApiException.invalidState("Cannot " + action + " while the shipment is " + status);
        }
    }

    private void moveTo(ShipmentStatus next) {
        this.status = next;
        this.updatedAt = Instant.now();
    }

    public void publish(Instant now, Instant matchDeadline) {
        require(EnumSet.of(ShipmentStatus.DRAFT), "publish");
        this.publishedAt = now;
        this.matchDeadline = matchDeadline;
        moveTo(ShipmentStatus.MATCHING);
    }

    /** Return shipments start matching straight away; they were created from a paid request. */
    public void startMatchingAsReturn(Instant now, Instant matchDeadline) {
        this.publishedAt = now;
        this.matchDeadline = matchDeadline;
        moveTo(ShipmentStatus.MATCHING);
    }

    public void chainCompleted(Instant paymentDueBy) {
        require(EnumSet.of(ShipmentStatus.MATCHING), "complete the chain");
        this.paymentDueBy = paymentDueBy;
        moveTo(ShipmentStatus.AWAITING_PAYMENT);
    }

    public void chainBroken() {
        if (status == ShipmentStatus.AWAITING_PAYMENT) {
            this.paymentDueBy = null;
            moveTo(ShipmentStatus.MATCHING);
        }
    }

    public void activate(Instant now) {
        if (prepaid) {
            require(EnumSet.of(ShipmentStatus.MATCHING, ShipmentStatus.AWAITING_PAYMENT), "activate");
        } else {
            require(EnumSet.of(ShipmentStatus.AWAITING_PAYMENT), "activate");
        }
        this.activatedAt = now;
        this.paymentDueBy = null;
        moveTo(ShipmentStatus.ACTIVE);
    }

    public void pickedUp(boolean finalLegHasIt) {
        require(EnumSet.of(ShipmentStatus.ACTIVE), "record pickup");
        moveTo(finalLegHasIt ? ShipmentStatus.OUT_FOR_DELIVERY : ShipmentStatus.IN_TRANSIT);
    }

    public void outForDelivery() {
        require(EnumSet.of(ShipmentStatus.IN_TRANSIT, ShipmentStatus.DELIVERY_FAILED, ShipmentStatus.OUT_FOR_DELIVERY), "go out for delivery");
        moveTo(ShipmentStatus.OUT_FOR_DELIVERY);
    }

    /** The final partner handed the parcel to a replacement, so it is travelling again. */
    public void backInTransit() {
        require(EnumSet.of(ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERY_FAILED), "move back in transit");
        moveTo(ShipmentStatus.IN_TRANSIT);
    }

    public void delivered(Instant now) {
        require(EnumSet.of(ShipmentStatus.OUT_FOR_DELIVERY), "mark delivered");
        this.deliveredAt = now;
        this.needsReplacement = false;
        moveTo(ShipmentStatus.DELIVERED);
    }

    public void deliveryFailed() {
        require(EnumSet.of(ShipmentStatus.OUT_FOR_DELIVERY), "log a failed attempt");
        moveTo(ShipmentStatus.DELIVERY_FAILED);
    }

    public void returnRequested() {
        require(EnumSet.of(ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERY_FAILED), "request a return");
        this.needsReplacement = false;
        moveTo(ShipmentStatus.RETURN_REQUESTED);
    }

    public void returned() {
        require(EnumSet.of(ShipmentStatus.RETURN_REQUESTED), "close the return");
        moveTo(ShipmentStatus.RETURNED);
    }

    public void cancel() {
        require(EnumSet.of(ShipmentStatus.DRAFT, ShipmentStatus.MATCHING, ShipmentStatus.AWAITING_PAYMENT, ShipmentStatus.ACTIVE), "cancel");
        this.needsReplacement = false;
        moveTo(ShipmentStatus.CANCELLED);
    }

    public void expire() {
        require(EnumSet.of(ShipmentStatus.MATCHING, ShipmentStatus.AWAITING_PAYMENT), "expire");
        moveTo(ShipmentStatus.EXPIRED);
    }

    // ------------------------------------------------------------------ setup (DRAFT only)

    public void setPickup(Point point, byte[] addressEnc, String label, String contactName, byte[] contactPhoneEnc) {
        this.pickupPoint = point;
        this.pickupAddressEnc = addressEnc;
        this.pickupLabel = label;
        this.pickupContactName = contactName;
        this.pickupContactPhoneEnc = contactPhoneEnc;
    }

    public void setDrop(Point point, byte[] addressEnc, String label, byte[] receiverNameEnc, byte[] receiverPhoneEnc) {
        this.dropPoint = point;
        this.dropAddressEnc = addressEnc;
        this.dropLabel = label;
        this.receiverNameEnc = receiverNameEnc;
        this.receiverPhoneEnc = receiverPhoneEnc;
    }

    public void setRoute(LineString route, int distanceM, int durationS) {
        this.route = route;
        this.routeDistanceM = distanceM;
        this.routeDurationS = durationS;
    }

    public void setWindow(Instant preferredPickupAt, Instant deliverBy) {
        this.preferredPickupAt = preferredPickupAt;
        this.deliverBy = deliverBy;
    }

    public void setPrice(long chargePaise, long feePaise, String breakdownJson) {
        this.deliveryChargePaise = chargePaise;
        this.platformFeePaise = feePaise;
        this.totalPricePaise = chargePaise + feePaise;
        this.priceBreakdown = breakdownJson;
    }

    public void markReturnOf(UUID parentId, UUID custodianId) {
        this.type = "RETURN";
        this.parentShipmentId = parentId;
        this.initialCustodianId = custodianId;
        this.prepaid = true;
    }

    public void setSpeedTier(SpeedTier tier) { this.speedTier = tier; }
    public void setNeedsReplacement(boolean needs) { this.needsReplacement = needs; this.updatedAt = Instant.now(); }
    public void setTrackingTokenHash(String hash) { this.trackingTokenHash = hash; }
    public void setPaymentDueBy(Instant at) { this.paymentDueBy = at; }
    public void extendMatchDeadline(Instant at) { this.matchDeadline = at; }

    // ------------------------------------------------------------------ getters

    public UUID getId() { return id; }
    public String getPublicCode() { return publicCode; }
    public UUID getSenderId() { return senderId; }
    public String getType() { return type; }
    public boolean isReturn() { return "RETURN".equals(type); }
    public UUID getParentShipmentId() { return parentShipmentId; }
    public ShipmentStatus getStatus() { return status; }
    public SpeedTier getSpeedTier() { return speedTier; }
    public Point getPickupPoint() { return pickupPoint; }
    public byte[] getPickupAddressEnc() { return pickupAddressEnc; }
    public String getPickupLabel() { return pickupLabel; }
    public String getPickupContactName() { return pickupContactName; }
    public byte[] getPickupContactPhoneEnc() { return pickupContactPhoneEnc; }
    public Point getDropPoint() { return dropPoint; }
    public byte[] getDropAddressEnc() { return dropAddressEnc; }
    public String getDropLabel() { return dropLabel; }
    public byte[] getReceiverNameEnc() { return receiverNameEnc; }
    public byte[] getReceiverPhoneEnc() { return receiverPhoneEnc; }
    public LineString getRoute() { return route; }
    public int getRouteDistanceM() { return routeDistanceM == null ? 0 : routeDistanceM; }
    public int getRouteDurationS() { return routeDurationS == null ? 0 : routeDurationS; }
    public Instant getPreferredPickupAt() { return preferredPickupAt; }
    public Instant getDeliverBy() { return deliverBy; }
    public Instant getMatchDeadline() { return matchDeadline; }
    public Instant getPaymentDueBy() { return paymentDueBy; }
    public long getDeliveryChargePaise() { return deliveryChargePaise == null ? 0 : deliveryChargePaise; }
    public long getPlatformFeePaise() { return platformFeePaise == null ? 0 : platformFeePaise; }
    public long getTotalPricePaise() { return totalPricePaise == null ? 0 : totalPricePaise; }
    public String getPriceBreakdown() { return priceBreakdown; }
    public boolean isPrepaid() { return prepaid; }
    public UUID getInitialCustodianId() { return initialCustodianId; }
    public boolean isNeedsReplacement() { return needsReplacement; }
    public String getTrackingTokenHash() { return trackingTokenHash; }
    public Instant getPublishedAt() { return publishedAt; }
    public Instant getActivatedAt() { return activatedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public Instant getCreatedAt() { return createdAt; }
}
