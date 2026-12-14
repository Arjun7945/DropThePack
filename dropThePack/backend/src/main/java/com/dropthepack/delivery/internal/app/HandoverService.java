package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.internal.domain.Handover;
import com.dropthepack.delivery.internal.domain.HandoverPhoto;
import com.dropthepack.delivery.internal.domain.HandoverPhotoRepository;
import com.dropthepack.delivery.internal.domain.HandoverRepository;
import com.dropthepack.delivery.internal.domain.HandoverStatus;
import com.dropthepack.delivery.internal.domain.HandoverType;
import com.dropthepack.delivery.internal.domain.PackageCondition;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.media.MediaPurpose;
import com.dropthepack.messaging.SmsGateway;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.PhoneNumbers;
import com.dropthepack.shared.tx.AfterCommit;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The moment a parcel changes hands.
 * <p>Pickup and relay: the giver shows a code, the taker types it, photographs the parcel and records its
 * condition, and both confirm. Final delivery: the partner photographs the parcel at the door, an OTP is
 * sent to the receiver by SMS, and the partner enters it.
 * <p>Wrong codes are counted even though the call reports a failure, so these methods return an outcome
 * instead of throwing; the controller turns a failed outcome into an error after the commit.
 */
@Service
public class HandoverService {

    private final ShipmentRepository shipments;
    private final HandoverRepository handovers;
    private final HandoverPhotoRepository handoverPhotos;
    private final SegmentRepository segments;
    private final ChainService chain;
    private final ReturnService returns;
    private final ScheduleService schedule;
    private final HandoverCodes codes;
    private final TestCodes testCodes;
    private final ViewAssembler views;
    private final MediaFacade media;
    private final SmsGateway sms;
    private final FieldCipher cipher;
    private final Timeline timeline;
    private final ApplicationEventPublisher events;
    private final DtpProperties props;
    private final Clock clock;

    HandoverService(ShipmentRepository shipments, HandoverRepository handovers, HandoverPhotoRepository handoverPhotos, SegmentRepository segments,
                    ChainService chain, ReturnService returns, ScheduleService schedule, HandoverCodes codes, TestCodes testCodes,
                    ViewAssembler views, MediaFacade media, SmsGateway sms, FieldCipher cipher, Timeline timeline,
                    ApplicationEventPublisher events, DtpProperties props, Clock clock) {
        this.shipments = shipments;
        this.handovers = handovers;
        this.handoverPhotos = handoverPhotos;
        this.segments = segments;
        this.chain = chain;
        this.returns = returns;
        this.schedule = schedule;
        this.codes = codes;
        this.testCodes = testCodes;
        this.views = views;
        this.media = media;
        this.sms = sms;
        this.cipher = cipher;
        this.timeline = timeline;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    public record HandoverState(UUID id, UUID shipmentId, String publicCode, String type, String status, String role,
                                String code, Instant codeExpiresAt, int attemptsLeft, int otpSendsLeft,
                                String condition, String conditionNotes, boolean giverConfirmed,
                                boolean takerConfirmed, List<Views.Photo> photos, Instant scheduledAt,
                                String testCode) {}

    public enum Outcome { OK, INVALID, LOCKED, EXPIRED }

    public record CheckResult(Outcome outcome, int attemptsLeft, HandoverState state) {}

    public record OtpSent(String maskedPhone, Instant expiresAt, int sendsLeft) {}

    private enum Role { GIVER, TAKER }

    private record Ctx(Shipment shipment, Handover handover, Segment from, Segment to, Role role) {}

    // ================================================================ read

    @Transactional(readOnly = true)
    public HandoverState get(UUID userId, UUID handoverId) {
        Handover h = handovers.findById(handoverId).orElseThrow(() -> ApiException.notFound("Handover"));
        Segment from = h.getFromSegmentId() == null ? null : segments.findById(h.getFromSegmentId()).orElse(null);
        Segment to = h.getToSegmentId() == null ? null : segments.findById(h.getToSegmentId()).orElse(null);
        Role role = roleOf(h, from, to, userId);
        if (role == null) {
            throw ApiException.notFound("Handover");
        }
        Shipment s = shipments.findById(h.getShipmentId()).orElseThrow(() -> ApiException.notFound("Shipment"));
        return state(s, h, role);
    }

    // ================================================================ code (pickup and relay)

    /** The giver asks for a new code, e.g. after it expired or locked. */
    @Transactional
    public HandoverState refreshCode(UUID userId, UUID handoverId) {
        Ctx c = load(userId, handoverId);
        requireRole(c, Role.GIVER);
        if (c.handover().getType() == HandoverType.FINAL) {
            throw ApiException.invalidState("Final delivery uses a receiver OTP");
        }
        codes.issue(c.handover());
        return state(c.shipment(), c.handover(), c.role());
    }

    @Transactional
    public CheckResult verifyCode(UUID userId, UUID handoverId, String code) {
        Ctx c = load(userId, handoverId);
        requireRole(c, Role.TAKER);
        Handover h = c.handover();
        if (h.getType() == HandoverType.FINAL) {
            throw ApiException.invalidState("Final delivery uses a receiver OTP");
        }
        if (h.getStatus() == HandoverStatus.CODE_VERIFIED || h.getStatus() == HandoverStatus.CONDITION_RECORDED) {
            return new CheckResult(Outcome.OK, 0, state(c.shipment(), h, c.role()));
        }
        requireReadyToMeet(c);
        if (h.getStatus() == HandoverStatus.LOCKED) {
            return new CheckResult(Outcome.LOCKED, 0, null);
        }
        if (h.getStatus() != HandoverStatus.CODE_ISSUED) {
            throw ApiException.invalidState("No code has been issued for this handover yet");
        }
        if (codes.expired(h)) {
            return new CheckResult(Outcome.EXPIRED, 0, null);
        }
        int max = props.rules().maxCodeAttempts();
        if (!codes.matches(h, code)) {
            h.failedAttempt(max);
            return new CheckResult(h.getStatus() == HandoverStatus.LOCKED ? Outcome.LOCKED : Outcome.INVALID,
                    Math.max(0, max - h.getCodeAttempts()), null);
        }
        h.codeVerified(clock.instant());
        timeline.add(c.shipment().getId(), "CODE_VERIFIED", userId, label(h) + ": code verified");
        return new CheckResult(Outcome.OK, 0, state(c.shipment(), h, c.role()));
    }

    /** The taker photographs the parcel and states its condition. Anything but GOOD needs a note. */
    @Transactional
    public HandoverState recordCondition(UUID userId, UUID handoverId, PackageCondition condition, String notes,
                                         List<UUID> photoIds, List<UUID> issuePhotoIds) {
        Ctx c = load(userId, handoverId);
        requireRole(c, Role.TAKER);
        Handover h = c.handover();
        if (photoIds == null || photoIds.isEmpty()) {
            throw new ApiException(ErrorCode.PHOTO_REQUIRED, "Take at least one photo of the parcel");
        }
        if (condition != PackageCondition.GOOD && (notes == null || notes.isBlank())) {
            throw ApiException.badRequest("Describe the problem with the parcel");
        }
        MediaPurpose purpose = h.getType() == HandoverType.PICKUP ? MediaPurpose.PICKUP : MediaPurpose.HANDOVER;
        h.recordCondition(condition, notes == null ? null : notes.strip());
        for (UUID id : photoIds) {
            media.requireUploaded(id, userId, purpose);
            handoverPhotos.save(new HandoverPhoto(h.getId(), id, HandoverPhoto.Kind.CONDITION, userId));
        }
        if (issuePhotoIds != null) {
            for (UUID id : issuePhotoIds) {
                media.requireUploaded(id, userId, purpose, MediaPurpose.INCIDENT);
                handoverPhotos.save(new HandoverPhoto(h.getId(), id, HandoverPhoto.Kind.ISSUE_DETAIL, userId));
            }
        }
        if (condition != PackageCondition.GOOD) {
            timeline.add(c.shipment().getId(), "CONDITION_ISSUE", userId,
                    label(h) + ": parcel reported " + condition.name().toLowerCase().replace('_', ' '));
            events.publishEvent(new DeliveryEvents.ConditionIssueReported(c.shipment().getId(), h.getId(), userId,
                    condition.name(), notes));
        }
        return state(c.shipment(), h, c.role());
    }

    /**
     * Both sides confirm the exchange. A pickup completes on the taker's confirmation (the sender showing
     * the code is their consent); a relay needs both partners, because custody moves between them.
     */
    @Transactional
    public HandoverState confirm(UUID userId, UUID handoverId) {
        Ctx c = load(userId, handoverId);
        Handover h = c.handover();
        if (h.getType() == HandoverType.FINAL) {
            throw ApiException.invalidState("Final delivery is closed with the receiver's OTP");
        }
        if (h.getStatus().isDone()) {
            return state(c.shipment(), h, c.role());
        }
        if (h.getStatus() != HandoverStatus.CONDITION_RECORDED) {
            throw ApiException.invalidState("Verify the code and record the parcel's condition first");
        }
        Instant now = clock.instant();
        if (c.role() == Role.GIVER) {
            h.giverConfirms(now);
        } else {
            h.takerConfirms(now);
        }
        boolean ready = h.getTakerConfirmedAt() != null
                && (h.getType() == HandoverType.PICKUP || h.getGiverConfirmedAt() != null);
        if (ready) {
            completeExchange(c, now);
        }
        return state(c.shipment(), h, c.role());
    }

    private void completeExchange(Ctx c, Instant now) {
        Shipment s = c.shipment();
        Handover h = c.handover();
        h.complete(now);
        Segment to = c.to();
        to.takeCustody(now);
        schedule.started(s, to, now);
        UUID fromPartner = null;
        if (c.from() != null) {
            Segment from = c.from();
            fromPartner = from.getPartnerId();
            from.complete(now);
            events.publishEvent(new DeliveryEvents.SegmentCompleted(s.getId(), from.getId(), from.getPartnerId(),
                    from.getEarningPaise(), from.getBonusPaise(), from.isLateReported()));
        }
        boolean withIssue = h.getStatus() == HandoverStatus.COMPLETED_WITH_ISSUE;
        if (h.getType() == HandoverType.PICKUP) {
            s.pickedUp(to.isFinal());
            timeline.add(s.getId(), "PICKED_UP", to.getPartnerId(), "Parcel collected from " + s.getPickupLabel());
            events.publishEvent(new DeliveryEvents.PickupCompleted(s.getId(), s.getSenderId(), to.getPartnerId()));
            if (s.isReturn()) {
                returns.onReturnPickedUp(s);
            }
        } else {
            timeline.add(s.getId(), "HANDED_OVER", to.getPartnerId(), "Parcel handed over at " + to.getStartLabel());
            if (to.isFinal() && s.getStatus() == ShipmentStatus.IN_TRANSIT) {
                s.outForDelivery();
            }
        }
        if (to.isFinal() && s.getStatus() == ShipmentStatus.OUT_FOR_DELIVERY) {
            events.publishEvent(new DeliveryEvents.OutForDelivery(s.getId(), s.getSenderId(), to.getPartnerId()));
        }
        if (s.isNeedsReplacement() && segments.findByShipmentAndStatuses(s.getId(), EnumSet.of(SegmentStatus.OPEN)).isEmpty()) {
            s.setNeedsReplacement(false);
        }
        schedule.recompute(s);
        events.publishEvent(new DeliveryEvents.HandoverCompleted(s.getId(), h.getId(), h.getType().name(), fromPartner,
                to.getPartnerId(), s.getSenderId(), withIssue));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(s.getId(), s.getStatus().name()));
    }

    // ================================================================ final delivery

    @Transactional
    public HandoverState closingPhoto(UUID userId, UUID handoverId, UUID mediaId) {
        Ctx c = loadFinal(userId, handoverId);
        media.requireUploaded(mediaId, userId, MediaPurpose.DELIVERY);
        if (c.shipment().getStatus() == ShipmentStatus.DELIVERY_FAILED) {
            c.shipment().outForDelivery();
            events.publishEvent(new DeliveryEvents.OutForDelivery(c.shipment().getId(), c.shipment().getSenderId(), userId));
        }
        c.handover().closingPhotoTaken();
        handoverPhotos.save(new HandoverPhoto(c.handover().getId(), mediaId, HandoverPhoto.Kind.CLOSING, userId));
        return state(c.shipment(), c.handover(), c.role());
    }

    @Transactional
    public OtpSent sendOtp(UUID userId, UUID handoverId) {
        Ctx c = loadFinal(userId, handoverId);
        Handover h = c.handover();
        int maxSends = props.rules().maxOtpResends() + 1;
        if (h.getOtpSends() >= maxSends) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "The OTP was sent too many times. Mark the receiver unavailable or call support.");
        }
        String otp = codes.issueOtp(h);
        testCodes.remember(h.getId(), otp);
        Shipment s = c.shipment();
        String phone = cipher.decrypt(s.getReceiverPhoneEnc());
        String code = s.getPublicCode();
        AfterCommit.run(() -> sms.sendDeliveryOtp(phone, otp, code));
        timeline.add(s.getId(), "OTP_SENT", userId, "Delivery OTP sent to the receiver");
        return new OtpSent(PhoneNumbers.mask(phone), h.getCodeExpiresAt(), maxSends - h.getOtpSends());
    }

    @Transactional
    public CheckResult deliver(UUID userId, UUID handoverId, String otp) {
        Ctx c = loadFinal(userId, handoverId);
        Handover h = c.handover();
        if (h.getStatus() == HandoverStatus.LOCKED) {
            return new CheckResult(Outcome.LOCKED, 0, null);
        }
        if (h.getStatus() != HandoverStatus.OTP_SENT) {
            throw ApiException.invalidState("Send the OTP to the receiver first");
        }
        if (codes.expired(h)) {
            return new CheckResult(Outcome.EXPIRED, 0, null);
        }
        int max = props.rules().maxCodeAttempts();
        if (!codes.matches(h, otp)) {
            h.failedAttempt(max);
            return new CheckResult(h.getStatus() == HandoverStatus.LOCKED ? Outcome.LOCKED : Outcome.INVALID,
                    Math.max(0, max - h.getCodeAttempts()), null);
        }
        Instant now = clock.instant();
        Shipment s = c.shipment();
        Segment last = c.from();
        h.delivered(now);
        last.complete(now);
        s.delivered(now);
        timeline.add(s.getId(), "DELIVERED", userId, "Delivered to the receiver");
        events.publishEvent(new DeliveryEvents.SegmentCompleted(s.getId(), last.getId(), userId, last.getEarningPaise(),
                last.getBonusPaise(), last.isLateReported()));
        events.publishEvent(new DeliveryEvents.ShipmentDelivered(s.getId(), s.getSenderId(), userId, s.getType(),
                s.getParentShipmentId()));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(s.getId(), s.getStatus().name()));
        if (s.isReturn()) {
            returns.onReturnDelivered(s);
        }
        return new CheckResult(Outcome.OK, 0, state(s, h, c.role()));
    }

    /** Nobody to receive the parcel. The partner keeps it; the sender decides to retry or return it. */
    @Transactional
    public HandoverState receiverUnavailable(UUID userId, UUID handoverId, String notes, UUID photoId) {
        Ctx c = loadFinal(userId, handoverId);
        if (photoId != null) {
            media.requireUploaded(photoId, userId, MediaPurpose.DELIVERY, MediaPurpose.INCIDENT);
            handoverPhotos.save(new HandoverPhoto(c.handover().getId(), photoId, HandoverPhoto.Kind.ISSUE_DETAIL, userId));
        }
        c.handover().attemptFailed();
        Shipment s = c.shipment();
        if (s.getStatus() == ShipmentStatus.OUT_FOR_DELIVERY) {
            s.deliveryFailed();
        }
        timeline.add(s.getId(), "DELIVERY_FAILED", userId,
                "Receiver unavailable" + (notes == null || notes.isBlank() ? "" : ": " + notes.strip()));
        events.publishEvent(new DeliveryEvents.DeliveryAttemptFailed(s.getId(), s.getSenderId(), userId));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(s.getId(), s.getStatus().name()));
        return state(s, c.handover(), c.role());
    }

    // ================================================================ helpers

    private Ctx load(UUID userId, UUID handoverId) {
        Handover peek = handovers.findById(handoverId).orElseThrow(() -> ApiException.notFound("Handover"));
        Shipment s = chain.lockShipment(peek.getShipmentId());
        Handover h = chain.lockHandover(handoverId);
        if (h.getStatus() == HandoverStatus.SUPERSEDED) {
            throw ApiException.invalidState("This handover was replaced; refresh the shipment");
        }
        Segment from = h.getFromSegmentId() == null ? null : segments.findById(h.getFromSegmentId()).orElse(null);
        Segment to = h.getToSegmentId() == null ? null : segments.findById(h.getToSegmentId()).orElse(null);
        Role role = roleOf(h, from, to, userId);
        if (role == null) {
            throw ApiException.notFound("Handover");
        }
        return new Ctx(s, h, from, to, role);
    }

    private Ctx loadFinal(UUID userId, UUID handoverId) {
        Ctx c = load(userId, handoverId);
        if (c.handover().getType() != HandoverType.FINAL) {
            throw ApiException.invalidState("This is not a final delivery");
        }
        requireRole(c, Role.GIVER);
        if (c.from() == null || c.from().getStatus() != SegmentStatus.IN_CUSTODY) {
            throw ApiException.invalidState("You are not holding the parcel");
        }
        ShipmentStatus st = c.shipment().getStatus();
        if (st != ShipmentStatus.OUT_FOR_DELIVERY && st != ShipmentStatus.DELIVERY_FAILED) {
            throw ApiException.invalidState("The parcel is not out for delivery");
        }
        return c;
    }

    /** The taker may only verify once the giver actually has the parcel and the taker's leg is confirmed. */
    private void requireReadyToMeet(Ctx c) {
        if (c.to() == null || c.to().getStatus() != SegmentStatus.CONFIRMED) {
            throw ApiException.invalidState("Your leg is not confirmed yet");
        }
        if (c.handover().getType() == HandoverType.PICKUP) {
            if (c.shipment().getStatus() != ShipmentStatus.ACTIVE) {
                throw ApiException.invalidState("The parcel is not ready for pickup");
            }
        } else if (c.from() == null || (c.from().getStatus() != SegmentStatus.IN_CUSTODY
                && c.from().getStatus() != SegmentStatus.HANDOFF_PENDING)) {
            throw ApiException.invalidState("The previous partner does not have the parcel yet");
        }
    }

    private Role roleOf(Handover h, Segment from, Segment to, UUID userId) {
        UUID giver = from == null ? h.getGiverUserId() : from.getPartnerId();
        if (userId.equals(giver)) {
            return Role.GIVER;
        }
        if (to != null && userId.equals(to.getPartnerId())) {
            return Role.TAKER;
        }
        return null;
    }

    private static void requireRole(Ctx c, Role role) {
        if (c.role() != role) {
            throw ApiException.forbidden(role == Role.GIVER ? "Only the person handing over can do this"
                    : "Only the person receiving the parcel can do this");
        }
    }

    private HandoverState state(Shipment s, Handover h, Role role) {
        boolean giver = role == Role.GIVER;
        boolean showCode = giver && h.getType() != HandoverType.FINAL
                && (h.getStatus() == HandoverStatus.CODE_ISSUED || h.getStatus() == HandoverStatus.LOCKED);
        int max = props.rules().maxCodeAttempts();
        return new HandoverState(h.getId(), s.getId(), s.getPublicCode(), h.getType().name(), h.getStatus().name(),
                role == null ? null : role.name(), showCode ? codes.reveal(h) : null,
                showCode || h.getStatus() == HandoverStatus.OTP_SENT ? h.getCodeExpiresAt() : null,
                Math.max(0, max - h.getCodeAttempts()), Math.max(0, props.rules().maxOtpResends() + 1 - h.getOtpSends()),
                h.getCondition() == null ? null : h.getCondition().name(), h.getConditionNotes(),
                h.getGiverConfirmedAt() != null, h.getTakerConfirmedAt() != null, views.handoverPhotos(h.getId()),
                h.getScheduledAt(),
                giver && h.getStatus() == HandoverStatus.OTP_SENT ? testCodes.of(h.getId()) : null);
    }

    private static String label(Handover h) {
        return switch (h.getType()) {
            case PICKUP -> "Pickup";
            case RELAY -> "Relay handover";
            case FINAL -> "Delivery";
        };
    }
}
