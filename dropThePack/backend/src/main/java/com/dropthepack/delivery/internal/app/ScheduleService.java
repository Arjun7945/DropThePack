package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.internal.domain.Handover;
import com.dropthepack.delivery.internal.domain.HandoverRepository;
import com.dropthepack.delivery.internal.domain.HandoverType;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.partner.JourneyView;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.Geo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Lays the relay chain out in time. Each leg starts when the parcel is ready at its start point (the
 * previous leg's planned end plus the handover buffer) or when its partner sets off, whichever is later.
 * Legs already moving keep their real start; finished legs anchor the chain at their real end.
 */
@Service
public class ScheduleService {

    /** Speed assumed for legs nobody has taken yet (metres per second, about 30 km/h). */
    private static final double OPEN_LEG_SPEED_MPS = 8.3;
    private static final Duration PREP_TIME = Duration.ofMinutes(10);

    private final SegmentRepository segments;
    private final HandoverRepository handovers;
    private final PartnerFacade partners;
    private final DtpProperties props;
    private final Clock clock;

    ScheduleService(SegmentRepository segments, HandoverRepository handovers, PartnerFacade partners,
                    DtpProperties props, Clock clock) {
        this.segments = segments;
        this.handovers = handovers;
        this.partners = partners;
        this.props = props;
        this.clock = clock;
    }

    /** Earliest moment the parcel can leave the pickup point. */
    public Instant chainStart(Shipment shipment) {
        Instant soonest = clock.instant().plus(PREP_TIME);
        Instant preferred = shipment.getPreferredPickupAt();
        return preferred != null && preferred.isAfter(soonest) ? preferred : soonest;
    }

    /** Recomputes planned times for every live leg and handover. Returns the planned arrival at the receiver. */
    public Instant recompute(Shipment shipment) {
        List<Segment> chain = segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE);
        double slack = props.matching().forTier(shipment.getSpeedTier().name()).scheduleSlack();
        Duration buffer = props.matching().handoverBuffer();
        Instant now = clock.instant();

        Instant ready = chainStart(shipment);
        Map<UUID, Instant> startOf = new HashMap<>();
        Instant lastEnd = ready;
        for (Segment s : chain) {
            Instant start;
            Instant end;
            Duration travel = travelTime(shipment, s, slack);
            switch (s.getStatus()) {
                case COMPLETED -> {
                    start = s.getActualStartAt() != null ? s.getActualStartAt() : ready;
                    end = s.getActualEndAt() != null ? s.getActualEndAt() : start.plus(travel);
                }
                case IN_CUSTODY, HANDOFF_PENDING -> {
                    start = s.getActualStartAt() != null ? s.getActualStartAt() : ready;
                    Instant planned = s.getPlannedEndAt() != null ? s.getPlannedEndAt() : start.plus(travel);
                    end = planned.isAfter(now) ? planned : now.plusSeconds(60);
                }
                default -> {
                    start = ready;
                    Instant departure = partnerDeparture(s);
                    if (departure != null && departure.isAfter(start)) {
                        start = departure;
                    }
                    end = start.plus(travel);
                }
            }
            if (!end.isAfter(start)) {
                end = start.plusSeconds(60);
            }
            if (s.getStatus() != SegmentStatus.COMPLETED) {
                s.schedule(start, end);
            }
            startOf.put(s.getId(), start);
            lastEnd = end;
            ready = end.plus(buffer);
        }

        for (Handover h : handovers.findLive(shipment.getId())) {
            if (h.getStatus().isDone()) {
                continue;
            }
            if (h.getType() == HandoverType.FINAL) {
                h.reschedule(lastEnd);
            } else if (h.getToSegmentId() != null && startOf.containsKey(h.getToSegmentId())) {
                h.reschedule(startOf.get(h.getToSegmentId()));
            }
        }
        return lastEnd;
    }

    /** The partner now holds the parcel: their leg runs from this moment, not from when it was planned to. */
    public void started(Shipment shipment, Segment s, Instant at) {
        s.schedule(at, at.plus(travelTime(shipment, s, slack(shipment))));
    }

    /**
     * Our own estimate of a leg's arrival, shown next to the partner's: the live one while they are on the way, else the
     * road time plus slack. Unlike the planned end it never includes the time the partner gave.
     */
    public Instant estimatedArrival(Shipment shipment, Segment s) {
        boolean carrying = s.getStatus() == SegmentStatus.IN_CUSTODY || s.getStatus() == SegmentStatus.HANDOFF_PENDING;
        if (carrying && s.getLiveEtaAt() != null) {
            return s.getLiveEtaAt();
        }
        if (s.getPartnerTravelS() == null || s.getPlannedStartAt() == null) {
            return s.getPlannedEndAt();
        }
        Instant arrival = s.getPlannedStartAt().plus(withSlack(roadSeconds(shipment, s), slack(shipment)));
        return carrying && arrival.isBefore(clock.instant()) ? s.getPlannedEndAt() : arrival;
    }

    /** When a partner could start an open leg, given what is planned before it and their own trip. */
    public Instant earliestStart(Segment open, JourneyView journey) {
        Instant start = clock.instant().plus(PREP_TIME);
        if (open.getPlannedStartAt() != null && open.getPlannedStartAt().isAfter(start)) {
            start = open.getPlannedStartAt();
        }
        return journey != null && journey.departureAt().isAfter(start) ? journey.departureAt() : start;
    }

    public double slack(Shipment shipment) {
        return props.matching().forTier(shipment.getSpeedTier().name()).scheduleSlack();
    }

    public static Duration withSlack(long seconds, double slack) {
        return Duration.ofSeconds(Math.max(60, Math.round(seconds * (1 + slack))));
    }

    /**
     * The road time plus the tier's slack, or the time the partner says they need when that is longer: the next
     * partner should not be left waiting for someone who already said they would be later.
     */
    private static Duration travelTime(Shipment shipment, Segment s, double slack) {
        Duration planned = withSlack(roadSeconds(shipment, s), slack);
        Duration partner = s.getPartnerTravelS() == null ? Duration.ZERO : Duration.ofSeconds(s.getPartnerTravelS());
        return partner.compareTo(planned) > 0 ? partner : planned;
    }

    /** The leg's own route when someone took it, its share of the parcel's route while it is open. */
    private static long roadSeconds(Shipment shipment, Segment s) {
        if (s.getEstDurationS() > 0) {
            return s.getEstDurationS();
        }
        if (shipment.getRouteDurationS() > 0) {
            return Math.round(shipment.getRouteDurationS() * (s.getEndFraction() - s.getStartFraction()));
        }
        return Math.round(Geo.distanceMeters(s.getStartPoint(), s.getEndPoint()) * 1.25 / OPEN_LEG_SPEED_MPS);
    }

    private Instant partnerDeparture(Segment s) {
        if (s.getJourneyId() == null || s.getStatus() == SegmentStatus.OPEN) {
            return null;
        }
        return partners.journey(s.getJourneyId()).map(JourneyView::departureAt).orElse(null);
    }
}
