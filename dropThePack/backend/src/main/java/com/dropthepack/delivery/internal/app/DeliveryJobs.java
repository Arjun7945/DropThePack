package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.internal.domain.Cancellation;
import com.dropthepack.delivery.internal.domain.CancellationRepository;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.shared.config.DtpProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Background rules: shipments that found no partners in time (or were not paid) expire, and replacement
 * legs nobody takes get a bonus and then go to support. Each shipment is handled in its own transaction
 * so one failure does not block the rest; ShedLock keeps the jobs single-instance in a cluster.
 */
@Component
class DeliveryJobs {

    private static final Logger log = LoggerFactory.getLogger(DeliveryJobs.class);
    private static final Duration RETURN_EXTENSION = Duration.ofHours(2);

    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final CancellationRepository cancellations;
    private final ChainService chain;
    private final Timeline timeline;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final DtpProperties props;
    private final Clock clock;

    DeliveryJobs(ShipmentRepository shipments, SegmentRepository segments, CancellationRepository cancellations,
                 ChainService chain, Timeline timeline, ApplicationEventPublisher events, TransactionTemplate tx,
                 DtpProperties props, Clock clock) {
        this.shipments = shipments;
        this.segments = segments;
        this.cancellations = cancellations;
        this.chain = chain;
        this.timeline = timeline;
        this.events = events;
        this.tx = tx;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT30S")
    @SchedulerLock(name = "delivery.expire", lockAtMostFor = "PT5M")
    void expireStale() {
        Instant now = clock.instant();
        Set<UUID> ids = new LinkedHashSet<>(shipments.findMatchingPastDeadline(ShipmentStatus.MATCHING, now));
        ids.addAll(shipments.findPaymentOverdue(now));
        for (UUID id : ids) {
            try {
                tx.executeWithoutResult(status -> expireOne(id));
            } catch (RuntimeException e) {
                log.warn("Could not expire shipment {}: {}", id, e.getMessage());
            }
        }
    }

    void expireOne(UUID id) {
        Shipment s = chain.lockShipment(id);
        Instant now = clock.instant();
        boolean matchingLate = s.getStatus() == ShipmentStatus.MATCHING && s.getMatchDeadline() != null
                && s.getMatchDeadline().isBefore(now);
        boolean paymentLate = s.getStatus() == ShipmentStatus.AWAITING_PAYMENT && s.getPaymentDueBy() != null
                && s.getPaymentDueBy().isBefore(now);
        if (!matchingLate && !paymentLate) {
            return;
        }
        if (s.isReturn()) {
            // A partner holds the parcel: a return never expires; support is asked to help instead.
            s.extendMatchDeadline(now.plus(RETURN_EXTENSION));
            segments.findByShipmentAndStatuses(id, List.of(SegmentStatus.OPEN)).forEach(seg ->
                    events.publishEvent(new DeliveryEvents.ReplacementStalled(id, seg.getId(), s.getSenderId())));
            return;
        }
        List<UUID> released = chain.dissolve(s);
        s.expire();
        cancellations.save(new Cancellation(id, null, null, "SYSTEM", Cancellation.Kind.SYSTEM_EXPIRY,
                paymentLate ? "PAYMENT_TIMEOUT" : "NO_PARTNERS", null, null, false, null,
                Cancellation.Status.APPROVED, 0, 0));
        timeline.add(id, "EXPIRED", null, paymentLate ? "Payment was not completed in time"
                : "No delivery partners were found in time");
        events.publishEvent(new DeliveryEvents.ShipmentExpired(id, s.getSenderId(), released));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(id, s.getStatus().name()));
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT45S")
    @SchedulerLock(name = "delivery.boost", lockAtMostFor = "PT5M")
    void boostReplacements() {
        DtpProperties.Matching m = props.matching();
        Instant now = clock.instant();
        for (Segment seg : segments.findStaleReplacements(now.minus(m.replacementEscalateAfter()), (short) 2)) {
            run(seg.getId(), 2, m.replacementBoostSecond());
        }
        for (Segment seg : segments.findStaleReplacements(now.minus(m.replacementBoostAfter()), (short) 1)) {
            run(seg.getId(), 1, m.replacementBoost());
        }
    }

    private void run(UUID segmentId, int level, double multiplier) {
        try {
            tx.executeWithoutResult(status -> boostOne(segmentId, level, multiplier));
        } catch (RuntimeException e) {
            log.warn("Could not boost leg {}: {}", segmentId, e.getMessage());
        }
    }

    void boostOne(UUID segmentId, int level, double multiplier) {
        Segment peek = segments.findById(segmentId).orElse(null);
        if (peek == null) {
            return;
        }
        Shipment s = chain.lockShipment(peek.getShipmentId());
        Segment seg = chain.lockSegment(segmentId);
        if (seg.getStatus() != SegmentStatus.OPEN || seg.getBoostLevel() >= level) {
            return;
        }
        long bonus = Math.round(seg.getEarningPaise() * Math.max(0, multiplier - 1) / 100.0) * 100;
        seg.boost(bonus, level);
        timeline.add(s.getId(), "REPLACEMENT_BOOSTED", null,
                level >= 2 ? "Still no replacement: bonus raised and support alerted" : "Bonus added to find a replacement faster");
        events.publishEvent(new DeliveryEvents.SegmentOpened(s.getId(), seg.getId(), seg.getSeq(), true,
                seg.getStartLabel(), seg.getEarningPaise(), bonus));
        if (level >= 2) {
            events.publishEvent(new DeliveryEvents.ReplacementStalled(s.getId(), seg.getId(), s.getSenderId()));
        }
    }
}
