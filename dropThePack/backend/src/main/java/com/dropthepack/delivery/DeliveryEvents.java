package com.dropthepack.delivery;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Domain events published by the delivery module. They are stored in the transactional outbox
 * (event_publication) and delivered to listeners in other modules after commit.
 */
public final class DeliveryEvents {

    private DeliveryEvents() {}

    public record ShipmentPublished(UUID shipmentId, UUID senderId, String publicCode) {}

    /** A leg became available to partners (new shipment, frontier moved, or a leg reopened). */
    public record SegmentOpened(UUID shipmentId, UUID segmentId, int seq, boolean urgent, String startLabel,
                                long earningPaise, long bonusPaise) {}

    public record SegmentReserved(UUID shipmentId, UUID segmentId, UUID partnerId, UUID senderId, int seq,
                                  boolean isFinal, String startLabel, String endLabel) {}

    public record SegmentReleased(UUID shipmentId, UUID segmentId, UUID partnerId, UUID senderId, String reason) {}

    public record ChainCompleted(UUID shipmentId, UUID senderId, boolean prepaid, Instant paymentDueBy) {}

    public record ShipmentActivated(UUID shipmentId, UUID senderId, List<UUID> partnerIds) {}

    public record PickupCompleted(UUID shipmentId, UUID senderId, UUID partnerId) {}

    public record HandoverCompleted(UUID shipmentId, UUID handoverId, String type, UUID fromPartnerId,
                                    UUID toPartnerId, UUID senderId, boolean withIssue) {}

    public record OutForDelivery(UUID shipmentId, UUID senderId, UUID finalPartnerId) {}

    /** A partner finished carrying a leg (handed over, delivered, or handed to a replacement). */
    public record SegmentCompleted(UUID shipmentId, UUID segmentId, UUID partnerId, long earningPaise,
                                   long bonusPaise, boolean late) {}

    public record ShipmentDelivered(UUID shipmentId, UUID senderId, UUID finalPartnerId, String type,
                                    UUID parentShipmentId) {}

    public record DeliveryAttemptFailed(UUID shipmentId, UUID senderId, UUID finalPartnerId) {}

    /** {@code paid} tells payment whether a refund (total minus fee) is due. */
    public record ShipmentCancelled(UUID shipmentId, UUID senderId, boolean paid, long feePaise,
                                    List<UUID> releasedPartnerIds) {}

    public record ShipmentExpired(UUID shipmentId, UUID senderId, List<UUID> releasedPartnerIds) {}

    public record ConditionIssueReported(UUID shipmentId, UUID handoverId, UUID reporterId, String condition,
                                         String notes) {}

    /** Every cancellation of a leg. Rating applies the penalty; support reviews PENDING_REVIEW ones. */
    public record CancellationRecorded(UUID cancellationId, UUID shipmentId, UUID segmentId, UUID partnerId,
                                       String kind, int penaltyPoints, boolean countsAsCancellation,
                                       boolean pendingReview, UUID senderId) {}

    /** Support decided on an emergency cancellation; {@code penaltyPoints} is the penalty still to apply (0 if accepted). */
    public record CancellationReviewed(UUID cancellationId, UUID partnerId, boolean emergencyConfirmed, int penaltyPoints) {}

    public record PartnerLate(UUID shipmentId, UUID segmentId, UUID partnerId, UUID senderId, UUID nextPartnerId,
                              long delayMinutes, Instant newEta) {}

    public record ReplacementStalled(UUID shipmentId, UUID segmentId, UUID senderId) {}

    public record ReturnCreated(UUID originalShipmentId, UUID returnShipmentId, UUID senderId, UUID custodianId) {}

    /** Generic status change, used for live screens. */
    public record ShipmentStatusChanged(UUID shipmentId, String status) {}
}
