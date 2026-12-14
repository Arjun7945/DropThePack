package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.internal.domain.Cancellation;
import com.dropthepack.delivery.internal.domain.CancellationRepository;
import com.dropthepack.delivery.internal.domain.Handover;
import com.dropthepack.delivery.internal.domain.HandoverRepository;
import com.dropthepack.delivery.internal.domain.HandoverStatus;
import com.dropthepack.delivery.internal.domain.HandoverType;
import com.dropthepack.delivery.internal.domain.PackageItem;
import com.dropthepack.delivery.internal.domain.PackageItemRepository;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.partner.JourneyView;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.partner.PartnerSnapshot;
import com.dropthepack.partner.VehicleView;
import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.geo.PolylineCodec;
import com.dropthepack.shared.persistence.RowLocks;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.locationtech.jts.geom.Point;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The relay chain: partners accepting legs, giving them up, and handing over mid-leg when they cannot
 * continue. Every change locks the shipment row first (then the partner, then the leg), so two
 * partners racing for the same leg are serialised and exactly one wins.
 */
@Service
public class ChainService {

    /** Legs a partner can hold at once across shipments count against max_parcels. */
    private static final Duration MAX_LEG_TIME = Duration.ofDays(2);
    private static final Set<SegmentStatus> CARRYING =
            EnumSet.of(SegmentStatus.RESERVED, SegmentStatus.CONFIRMED, SegmentStatus.IN_CUSTODY, SegmentStatus.HANDOFF_PENDING);

    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final HandoverRepository handovers;
    private final CancellationRepository cancellations;
    private final PackageItemRepository items;
    private final PartnerFacade partners;
    private final RoutesClient routes;
    private final RouteGeometry geometry;
    private final PricingService pricing;
    private final ScheduleService schedule;
    private final HandoverCodes codes;
    private final ActivationService activation;
    private final Timeline timeline;
    private final ApplicationEventPublisher events;
    private final DtpProperties props;
    private final Clock clock;
    private final JdbcTemplate jdbc;
    private final RowLocks rowLocks;

    ChainService(ShipmentRepository shipments, SegmentRepository segments, HandoverRepository handovers,
                 CancellationRepository cancellations, PackageItemRepository items, PartnerFacade partners,
                 RoutesClient routes, RouteGeometry geometry, PricingService pricing, ScheduleService schedule,
                 HandoverCodes codes, ActivationService activation, Timeline timeline,
                 ApplicationEventPublisher events, DtpProperties props, Clock clock, JdbcTemplate jdbc,
                 RowLocks rowLocks) {
        this.shipments = shipments;
        this.segments = segments;
        this.handovers = handovers;
        this.cancellations = cancellations;
        this.items = items;
        this.partners = partners;
        this.routes = routes;
        this.geometry = geometry;
        this.pricing = pricing;
        this.schedule = schedule;
        this.codes = codes;
        this.activation = activation;
        this.timeline = timeline;
        this.events = events;
        this.props = props;
        this.clock = clock;
        this.jdbc = jdbc;
        this.rowLocks = rowLocks;
    }

    /** {@code expectedArrivalAt}: when the partner says they will reach the end of their leg. */
    public record AcceptCommand(UUID vehicleId, UUID journeyId, LatLng drop, String dropLabel, Instant expectedArrivalAt) {}

    public record AcceptResult(UUID segmentId, UUID shipmentId, boolean wholeLeg, boolean finalLeg,
                               long earningPaise, boolean chainComplete) {}

    public record CancelCommand(String reasonCode, String reasonText, boolean emergency, LatLng location) {}

    // ================================================================ opening

    /** The first open leg of a newly published shipment covers the whole route. */
    public Segment openWholeRoute(Shipment s) {
        Segment seg = Segment.open(s.getId(), Segment.SEQ_STEP, s.getPickupPoint(), s.getPickupLabel(), 0,
                s.getDropPoint(), s.getDropLabel(), 1, false);
        seg.setEarning(s.getDeliveryChargePaise());
        segments.saveAndFlush(seg);
        schedule.recompute(s);
        events.publishEvent(new DeliveryEvents.SegmentOpened(s.getId(), seg.getId(), seg.getSeq(), false,
                seg.getStartLabel(), seg.getEarningPaise(), 0));
        return seg;
    }

    // ================================================================ accepting a leg

    @Transactional
    public AcceptResult accept(UUID partnerId, UUID segmentId, AcceptCommand cmd) {
        Segment peek = segments.findById(segmentId).orElseThrow(() -> ApiException.notFound("Leg"));
        PartnerSnapshot partner = partners.requireApproved(partnerId);
        if (cmd.vehicleId() == null) {
            throw ApiException.badRequest("Add a vehicle to your garage before you accept a parcel");
        }
        VehicleView vehicle = partners.vehicle(cmd.vehicleId())
                .filter(v -> v.partnerId().equals(partnerId) && v.active())
                .orElseThrow(() -> ApiException.badRequest("Choose one of your active vehicles"));
        JourneyView journey = null;
        if (cmd.journeyId() != null) {
            journey = partners.journey(cmd.journeyId())
                    .filter(j -> j.partnerId().equals(partnerId) && j.usable())
                    .orElseThrow(() -> ApiException.badRequest("Choose one of your planned journeys"));
        }
        // The routing call happens before any lock is taken: a leg's start point never changes.
        LatLng start = Geo.latLng(peek.getStartPoint());
        LatLng target = cmd.drop() != null ? cmd.drop() : Geo.latLng(peek.getEndPoint());
        RouteResult legRoute = routes.route(start, target, TravelMode.fromVehicle(vehicle.type()));

        Shipment shipment = lockShipment(peek.getShipmentId());
        lockPartner(partnerId);
        Segment seg = lockSegment(segmentId);
        if (seg.getStatus() != SegmentStatus.OPEN) {
            throw new ApiException(ErrorCode.LEG_TAKEN, "Another partner has already taken this leg");
        }
        boolean active = ShipmentStatus.ACTIVE_STATES.contains(shipment.getStatus());
        if (!active && shipment.getStatus() != ShipmentStatus.MATCHING) {
            throw ApiException.invalidState("This shipment is no longer looking for partners");
        }
        if (partnerId.equals(shipment.getSenderId())) {
            throw ApiException.forbidden("You cannot carry your own parcel");
        }
        if (partnerId.equals(shipment.getInitialCustodianId())
                || segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE).stream()
                        .anyMatch(s -> partnerId.equals(s.getPartnerId()))) {
            throw new ApiException(ErrorCode.ALREADY_IN_CHAIN, "You already carry a leg of this parcel");
        }
        checkCapacity(partner, partnerId, items.findByShipmentId(shipment.getId()));

        // ---- where the partner will hand the parcel over
        double startF = seg.getStartFraction();
        double endF = seg.getEndFraction();
        double minProgress = props.matching().minProgressMeters() / (double) Math.max(1, shipment.getRouteDistanceM());
        boolean whole = true;
        double dropF = endF;
        Point dropPoint = seg.getEndPoint();
        String dropLabel = seg.getEndLabel();
        if (cmd.drop() != null) {
            RouteGeometry.Projection pr = geometry.project(shipment.getId(), cmd.drop());
            boolean atEnd = Geo.distanceMeters(cmd.drop(), Geo.latLng(seg.getEndPoint())) <= props.matching().dropSnapMeters();
            int halfWidth = props.matching().forTier(shipment.getSpeedTier().name()).corridorHalfWidthMeters();
            if (!atEnd && pr.distanceMeters() > halfWidth) {
                throw new ApiException(ErrorCode.DROP_POINT_INVALID,
                        "The drop point is too far from the parcel's route",
                        Map.of("maxDistanceMeters", halfWidth, "distanceMeters", Math.round(pr.distanceMeters())));
            }
            boolean nearEnd = atEnd || pr.fraction() >= endF - minProgress;
            if (!nearEnd) {
                if (pr.fraction() < startF + minProgress) {
                    throw new ApiException(ErrorCode.DROP_POINT_INVALID,
                            "Carry the parcel further towards the receiver",
                            Map.of("minProgressMeters", props.matching().minProgressMeters()));
                }
                if (active) {
                    throw new ApiException(ErrorCode.DROP_POINT_INVALID, "Replacement legs must be carried to their end");
                }
                whole = false;
                dropF = pr.fraction();
                dropPoint = Geo.point(cmd.drop());
                dropLabel = cmd.dropLabel() == null || cmd.dropLabel().isBlank() ? "Handover point" : cmd.dropLabel().strip();
            }
        }
        boolean isFinal = whole && !seg.isFixedEnd() && endF >= 1.0;

        Point oldEnd = seg.getEndPoint();
        String oldEndLabel = seg.getEndLabel();
        boolean oldFixed = seg.isFixedEnd();
        long earning = active ? seg.getEarningPaise() : pricing.legEarning(shipment, startF, dropF, false, List.of());
        Instant now = clock.instant();
        Duration travel = legRoute.duration().isZero() ? Duration.ofMinutes(1) : legRoute.duration();
        seg.reserve(partnerId, cmd.journeyId(), vehicle.id(), dropPoint, dropLabel, dropF, isFinal,
                legRoute.distanceMeters(), (int) travel.toSeconds(), now, now.plus(travel), earning, now);
        seg.setRoute(legRoute.estimated() ? null : PolylineCodec.encode(legRoute.path()));
        segments.saveAndFlush(seg);

        if (!whole) {
            Integer nextSeq = nextLiveSeq(shipment.getId(), seg.getSeq());
            Segment rest = Segment.open(shipment.getId(), seqBetween(seg.getSeq(), nextSeq), dropPoint, dropLabel,
                    dropF, oldEnd, oldEndLabel, endF, oldFixed);
            rest.setEarning(pricing.legEarning(shipment, dropF, endF, false, List.of()));
            segments.saveAndFlush(rest);
            events.publishEvent(new DeliveryEvents.SegmentOpened(shipment.getId(), rest.getId(), rest.getSeq(), false,
                    rest.getStartLabel(), rest.getEarningPaise(), 0));
        }

        if (active) {
            seg.confirm();
            for (Handover h : handovers.findLive(shipment.getId())) {
                if (seg.getId().equals(h.getFromSegmentId()) && h.getType() == HandoverType.RELAY && !h.getStatus().isDone()) {
                    codes.issue(h);
                }
            }
        }

        Instant arrival = schedule.recompute(shipment);
        if (cmd.expectedArrivalAt() != null) {
            // counted from the planned start, so the promise moves along when the legs before this one do
            promiseArrival(seg, cmd.expectedArrivalAt(), travel);
            arrival = schedule.recompute(shipment);
        }
        if (!active && arrival.isAfter(shipment.getDeliverBy())) {
            throw new ApiException(ErrorCode.TIMING_NOT_FEASIBLE,
                    "With this leg the parcel would reach the receiver after the sender's deadline",
                    Map.of("plannedArrival", arrival.toString(), "deliverBy", shipment.getDeliverBy().toString()));
        }

        boolean anyOpen = hasOpenLegs(shipment.getId());
        if (active) {
            shipment.setNeedsReplacement(anyOpen);
        }
        events.publishEvent(new DeliveryEvents.SegmentReserved(shipment.getId(), seg.getId(), partnerId,
                shipment.getSenderId(), seg.getSeq(), isFinal, seg.getStartLabel(), seg.getEndLabel()));
        timeline.add(shipment.getId(), active ? "REPLACEMENT_ACCEPTED" : "LEG_ACCEPTED", partnerId,
                "A partner accepted the leg " + seg.getStartLabel() + " → " + seg.getEndLabel());

        boolean complete = false;
        if (!anyOpen && shipment.getStatus() == ShipmentStatus.MATCHING) {
            completeChain(shipment);
            complete = true;
        }
        return new AcceptResult(seg.getId(), shipment.getId(), whole, isFinal, seg.getEarningPaise(), complete);
    }

    private static void promiseArrival(Segment seg, Instant at, Duration road) {
        Duration needed = Duration.between(seg.getPlannedStartAt(), at);
        if (needed.compareTo(road.dividedBy(2)) < 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "That is sooner than the road allows. The trip alone takes about "
                    + Math.max(1, road.toMinutes()) + " minutes.", Map.of("expectedArrivalAt", "is too early"));
        }
        if (needed.compareTo(MAX_LEG_TIME) > 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Choose an arrival within two days of the start",
                    Map.of("expectedArrivalAt", "is too late"));
        }
        seg.setPartnerTravel(needed);
    }

    /** The partner corrects their own arrival time. Being later than planned is passed on to everyone waiting. */
    @Transactional
    public void changeExpectedArrival(UUID partnerId, UUID segmentId, Instant at) {
        Segment peek = segments.findById(segmentId).orElseThrow(() -> ApiException.notFound("Leg"));
        Shipment shipment = lockShipment(peek.getShipmentId());
        Segment seg = lockSegment(segmentId);
        if (!partnerId.equals(seg.getPartnerId())) {
            throw ApiException.notFound("Leg");
        }
        boolean carrying = seg.getStatus() == SegmentStatus.IN_CUSTODY;
        if (!carrying && seg.getStatus() != SegmentStatus.RESERVED && seg.getStatus() != SegmentStatus.CONFIRMED) {
            throw ApiException.invalidState("This leg is already finished");
        }
        Instant now = clock.instant();
        if (!at.isAfter(now)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Choose a time in the future",
                    Map.of("expectedArrivalAt", "is in the past"));
        }
        Instant before = seg.getPlannedEndAt();
        // while riding the road is partly behind them, so any future time is possible
        promiseArrival(seg, at, carrying ? Duration.ZERO : Duration.ofSeconds(seg.getEstDurationS()));
        if (carrying && at.isAfter(before)) {
            seg.schedule(seg.getPlannedStartAt(), at);
        }
        Instant arrival = schedule.recompute(shipment);
        if (!ShipmentStatus.ACTIVE_STATES.contains(shipment.getStatus()) && arrival.isAfter(shipment.getDeliverBy())) {
            throw new ApiException(ErrorCode.TIMING_NOT_FEASIBLE,
                    "With this time the parcel would reach the receiver after the sender's deadline",
                    Map.of("plannedArrival", arrival.toString(), "deliverBy", shipment.getDeliverBy().toString()));
        }
        timeline.add(shipment.getId(), "ARRIVAL_UPDATED", partnerId,
                "The partner updated when they expect to reach " + seg.getEndLabel());
        if (carrying && at.isAfter(before.plus(props.matching().lateGrace()))) {
            UUID next = segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE).stream()
                    .filter(x -> x.getSeq() > seg.getSeq()).findFirst().map(Segment::getPartnerId).orElse(null);
            events.publishEvent(new DeliveryEvents.PartnerLate(shipment.getId(), seg.getId(), partnerId,
                    shipment.getSenderId(), next, Duration.between(before, at).toMinutes(), at));
        }
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(shipment.getId(), shipment.getStatus().name()));
    }

    /** Every leg is taken: fix the earnings split and wait for payment (or start at once for prepaid returns). */
    private void completeChain(Shipment shipment) {
        List<Segment> chain = segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE);
        long charge = shipment.getDeliveryChargePaise();
        long others = 0;
        Segment last = null;
        for (Segment s : chain) {
            if (s.isFinal()) {
                last = s;
                continue;
            }
            long e = Math.round(charge * (s.getEndFraction() - s.getStartFraction()));
            s.setEarning(e);
            others += e;
        }
        if (last != null) {
            last.setEarning(Math.max(0, charge - others));
        }
        if (shipment.isPrepaid()) {
            activation.activate(shipment);
            return;
        }
        Instant due = clock.instant().plus(props.matching().paymentWindow());
        shipment.chainCompleted(due);
        timeline.add(shipment.getId(), "CHAIN_COMPLETE", null, "Every leg has a partner. Waiting for payment.");
        events.publishEvent(new DeliveryEvents.ChainCompleted(shipment.getId(), shipment.getSenderId(), false, due));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(shipment.getId(), shipment.getStatus().name()));
    }

    // ================================================================ giving a leg up

    @Transactional
    public void partnerCancel(UUID partnerId, UUID segmentId, CancelCommand cmd) {
        Segment peek = segments.findById(segmentId).orElseThrow(() -> ApiException.notFound("Leg"));
        Shipment shipment = lockShipment(peek.getShipmentId());
        Segment seg = lockSegment(segmentId);
        if (!partnerId.equals(seg.getPartnerId())) {
            throw ApiException.forbidden("This is not your leg");
        }
        DtpProperties.Rules rules = props.rules();
        boolean active = ShipmentStatus.ACTIVE_STATES.contains(shipment.getStatus());
        Instant now = clock.instant();
        switch (seg.getStatus()) {
            case RESERVED, CONFIRMED -> {
                Integer minutesBefore = seg.getPlannedStartAt() == null ? null
                        : (int) Duration.between(now, seg.getPlannedStartAt()).toMinutes();
                Cancellation.Kind kind;
                int penalty;
                if (cmd.emergency()) {
                    kind = Cancellation.Kind.DP_EMERGENCY;
                    penalty = 0;
                } else if (active && minutesBefore != null && minutesBefore < rules.cancelCutoffMinutes()) {
                    kind = Cancellation.Kind.DP_LATE;
                    penalty = rules.penaltyLate();
                } else {
                    kind = Cancellation.Kind.DP_STANDARD;
                    penalty = active ? rules.penaltyAvoidable() : rules.penaltyAvoidableSmall();
                }
                record(shipment, seg, partnerId, "PARTNER", kind, cmd, minutesBefore, false, penalty, 0);
                release(shipment, seg, "PARTNER_CANCELLED");
            }
            case IN_CUSTODY -> {
                Cancellation.Kind kind = cmd.emergency() ? Cancellation.Kind.DP_EMERGENCY : Cancellation.Kind.DP_LATE;
                int penalty = cmd.emergency() ? 0 : rules.penaltyLate();
                handOff(shipment, seg, cmd.location());
                record(shipment, seg, partnerId, "PARTNER", kind, cmd, null, true, penalty, 0);
            }
            default -> throw ApiException.invalidState("This leg can no longer be cancelled (" + seg.getStatus() + ")");
        }
    }

    /** The sender asks for a different partner on a leg that has not started. No penalty for the partner. */
    @Transactional
    public void senderChangePartner(UUID senderId, UUID shipmentId, UUID segmentId, String reason) {
        Shipment shipment = lockShipment(shipmentId);
        if (!shipment.getSenderId().equals(senderId)) {
            throw ApiException.notFound("Shipment");
        }
        Segment seg = lockSegment(segmentId);
        if (!seg.getShipmentId().equals(shipmentId)) {
            throw ApiException.notFound("Leg");
        }
        if (seg.getStatus() != SegmentStatus.RESERVED && seg.getStatus() != SegmentStatus.CONFIRMED) {
            throw ApiException.invalidState("You can change a partner only before they collect the parcel");
        }
        record(shipment, seg, senderId, "SENDER", Cancellation.Kind.SENDER_CHANGE_DP,
                new CancelCommand("SENDER_CHANGE", reason, false, null), null, false, 0, 0);
        release(shipment, seg, "SENDER_CHANGED_PARTNER");
    }

    /** Frees a leg nobody holds the parcel for, and reopens the gap it leaves. */
    private void release(Shipment shipment, Segment seg, String reason) {
        boolean active = ShipmentStatus.ACTIVE_STATES.contains(shipment.getStatus());
        UUID partnerId = seg.getPartnerId();
        long earning = seg.getEarningPaise();
        seg.release();
        segments.saveAndFlush(seg);
        if (shipment.getStatus() == ShipmentStatus.AWAITING_PAYMENT) {
            shipment.chainBroken();
            events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(shipment.getId(), shipment.getStatus().name()));
        }
        Segment reopened = reopen(shipment, seg, active, earning);
        if (active) {
            shipment.setNeedsReplacement(true);
        }
        schedule.recompute(shipment);
        timeline.add(shipment.getId(), "LEG_RELEASED", partnerId,
                "The leg " + seg.getStartLabel() + " → " + seg.getEndLabel() + " needs a new partner");
        events.publishEvent(new DeliveryEvents.SegmentReleased(shipment.getId(), seg.getId(), partnerId,
                shipment.getSenderId(), reason));
        events.publishEvent(new DeliveryEvents.SegmentOpened(shipment.getId(), reopened.getId(), reopened.getSeq(),
                active, reopened.getStartLabel(), reopened.getEarningPaise(), reopened.getBonusPaise()));
    }

    /**
     * Replaces a released leg with an open one, merging any open neighbours so the chain never holds
     * two open legs side by side. In a paid shipment the handovers are re-pointed at the new leg.
     */
    private Segment reopen(Shipment shipment, Segment gone, boolean active, long earning) {
        List<Segment> live = segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE);
        Segment prev = null;
        Segment next = null;
        for (Segment s : live) {
            if (s.getSeq() < gone.getSeq()) {
                prev = s;
            } else if (s.getSeq() > gone.getSeq() && next == null) {
                next = s;
            }
        }
        Set<UUID> absorbed = new HashSet<>();
        absorbed.add(gone.getId());
        int seq = gone.getSeq();
        Point start = gone.getStartPoint();
        String startLabel = gone.getStartLabel();
        double startF = gone.getStartFraction();
        long carry = earning;
        if (prev != null && prev.getStatus() == SegmentStatus.OPEN) {
            seq = prev.getSeq();
            start = prev.getStartPoint();
            startLabel = prev.getStartLabel();
            startF = prev.getStartFraction();
            carry += prev.getEarningPaise();
            prev.voidOpen();
            absorbed.add(prev.getId());
        }
        Point end = gone.getEndPoint();
        String endLabel = gone.getEndLabel();
        double endF = gone.getEndFraction();
        boolean fixed = next != null;
        if (next != null && next.getStatus() == SegmentStatus.OPEN) {
            end = next.getEndPoint();
            endLabel = next.getEndLabel();
            endF = next.getEndFraction();
            fixed = next.isFixedEnd();
            carry += next.getEarningPaise();
            next.voidOpen();
            absorbed.add(next.getId());
        }
        segments.flush();

        Segment fresh = Segment.open(shipment.getId(), seq, start, startLabel, startF, end, endLabel, endF, fixed);
        if (active) {
            fresh.markReplacement(gone.getId(), carry, 0, !fixed && endF >= 1.0);
        } else {
            fresh.setEarning(pricing.legEarning(shipment, startF, endF, false, List.of()));
        }
        segments.saveAndFlush(fresh);
        if (active) {
            rewire(shipment.getId(), absorbed, fresh);
        }
        return fresh;
    }

    private void rewire(UUID shipmentId, Set<UUID> absorbed, Segment fresh) {
        List<Handover> live = handovers.findLive(shipmentId);
        for (Handover h : live) {
            if (absorbed.contains(h.getFromSegmentId()) && absorbed.contains(h.getToSegmentId())) {
                h.supersede();
            }
        }
        handovers.flush();
        for (Handover h : live) {
            if (h.getStatus() == HandoverStatus.SUPERSEDED || h.getStatus().isDone()) {
                continue;
            }
            if (absorbed.contains(h.getFromSegmentId())) {
                h.rewire(fresh.getSeq(), fresh.getId(), null, null, null);
                if (h.getType() == HandoverType.RELAY) {
                    codes.issue(h);
                }
            }
            if (absorbed.contains(h.getToSegmentId())) {
                h.rewire(null, null, fresh.getId(), null, null);
            }
        }
        handovers.flush();
    }

    /**
     * The partner holds the parcel but cannot continue. They keep custody until a replacement meets them
     * where they are and takes the parcel with a verified code.
     */
    private void handOff(Shipment shipment, Segment seg, LatLng here) {
        if (here == null) {
            throw ApiException.badRequest("Your current location is needed so a replacement can meet you");
        }
        Handover outgoing = handovers.findLive(shipment.getId()).stream()
                .filter(h -> seg.getId().equals(h.getFromSegmentId()))
                .findFirst().orElse(null);
        if (outgoing != null && outgoing.getType() == HandoverType.FINAL && outgoing.getStatus() != HandoverStatus.SCHEDULED) {
            throw ApiException.invalidState("Finish the delivery attempt or mark the receiver unavailable first");
        }
        double startF = seg.getStartFraction();
        double endF = seg.getEndFraction();
        if (endF - startF < 0.00003) {
            throw ApiException.invalidState("You are already at the end of your leg; complete the handover there");
        }
        double meetF = Math.round(Math.min(endF - 0.00001, Math.max(startF + 0.00001,
                geometry.project(shipment.getId(), here).fraction())) * 100_000) / 100_000.0;
        long full = seg.getEarningPaise();
        long kept = Math.round(full * (meetF - startF) / (endF - startF));
        Integer nextSeq = nextLiveSeq(shipment.getId(), seg.getSeq());
        int newSeq = seqBetween(seg.getSeq(), nextSeq);
        boolean wasFinal = seg.isFinal();
        Point oldEnd = seg.getEndPoint();
        String oldEndLabel = seg.getEndLabel();
        Point meet = Geo.point(here);

        seg.handoffPending(meet, "Meeting point", meetF, kept);
        segments.saveAndFlush(seg);
        Segment replacement = Segment.open(shipment.getId(), newSeq, meet, "Meeting point", meetF, oldEnd, oldEndLabel,
                endF, nextSeq != null);
        replacement.markReplacement(seg.getId(), full - kept, 0, wasFinal);
        segments.saveAndFlush(replacement);

        if (outgoing != null) {
            outgoing.rewire(newSeq, replacement.getId(), null, null, null);
            if (outgoing.getType() == HandoverType.RELAY) {
                codes.issue(outgoing);
            }
            handovers.flush();
        }
        Handover meeting = handovers.saveAndFlush(new Handover(shipment.getId(), HandoverType.RELAY, seg.getSeq(),
                seg.getId(), replacement.getId(), null, meet, clock.instant()));
        codes.issue(meeting);

        if (wasFinal && (shipment.getStatus() == ShipmentStatus.OUT_FOR_DELIVERY
                || shipment.getStatus() == ShipmentStatus.DELIVERY_FAILED)) {
            shipment.backInTransit();
        }
        shipment.setNeedsReplacement(true);
        schedule.recompute(shipment);
        timeline.add(shipment.getId(), "HANDOFF_REQUESTED", seg.getPartnerId(),
                "The partner carrying the parcel cannot continue. A replacement is being found to meet them.");
        events.publishEvent(new DeliveryEvents.SegmentOpened(shipment.getId(), replacement.getId(), replacement.getSeq(),
                true, replacement.getStartLabel(), replacement.getEarningPaise(), 0));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(shipment.getId(), shipment.getStatus().name()));
    }

    // ================================================================ whole-chain operations

    /** Ends every leg nobody holds the parcel for (sender cancel, expiry). Returns the partners let go. */
    public List<UUID> dissolve(Shipment shipment) {
        List<UUID> released = new ArrayList<>();
        for (Segment s : segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE)) {
            switch (s.getStatus()) {
                case OPEN -> s.voidOpen();
                case RESERVED, CONFIRMED -> {
                    released.add(s.getPartnerId());
                    s.release();
                }
                default -> throw ApiException.invalidState("A partner already holds the parcel");
            }
        }
        handovers.findLive(shipment.getId()).forEach(Handover::supersede);
        return released;
    }

    /**
     * For a return: the custodian keeps the parcel; every later leg is let go without penalty and their
     * handovers are closed. The custodian's own leg ends when the return's first partner collects it.
     */
    public List<UUID> releaseAfter(Shipment shipment, Segment custodianLeg, UUID actorId) {
        List<UUID> released = new ArrayList<>();
        for (Segment s : segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE)) {
            if (s.getSeq() <= custodianLeg.getSeq()) {
                continue;
            }
            if (s.getStatus() == SegmentStatus.OPEN) {
                s.voidOpen();
            } else if (s.getStatus() == SegmentStatus.RESERVED || s.getStatus() == SegmentStatus.CONFIRMED) {
                released.add(s.getPartnerId());
                record(shipment, s, actorId, "SYSTEM", Cancellation.Kind.RETURN_RELEASE,
                        new CancelCommand("RETURN", "The parcel is going back to the sender", false, null), null,
                        false, 0, 0);
                s.release();
            }
        }
        for (Handover h : handovers.findLive(shipment.getId())) {
            if (!h.getStatus().isDone() && (custodianLeg.getId().equals(h.getFromSegmentId())
                    || !custodianLeg.getId().equals(h.getToSegmentId()))) {
                h.supersede();
            }
        }
        shipment.setNeedsReplacement(false);
        return released;
    }

    // ================================================================ helpers

    public Shipment lockShipment(UUID id) {
        return rowLocks.lock(Shipment.class, id).orElseThrow(() -> ApiException.notFound("Shipment"));
    }

    /** Lock a leg; take the shipment lock first. */
    public Segment lockSegment(UUID id) {
        return rowLocks.lock(Segment.class, id).orElseThrow(() -> ApiException.notFound("Leg"));
    }

    /** Lock a handover; take the shipment lock first. */
    public Handover lockHandover(UUID id) {
        return rowLocks.lock(Handover.class, id).orElseThrow(() -> ApiException.notFound("Handover"));
    }

    /** Serialises capacity checks for one partner across different shipments. */
    private void lockPartner(UUID partnerId) {
        jdbc.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 7))) x",
                Integer.class, partnerId.toString());
    }

    private void checkCapacity(PartnerSnapshot p, UUID partnerId, List<PackageItem> parcelItems) {
        int weight = parcelItems.stream().mapToInt(PackageItem::totalWeightG).sum();
        if (weight > p.maxWeightG()) {
            throw new ApiException(ErrorCode.OVER_CAPACITY, "This parcel is heavier than you can carry",
                    Map.of("parcelWeightG", weight, "maxWeightG", p.maxWeightG()));
        }
        int[] cap = sortedDesc(p.maxLengthMm(), p.maxWidthMm(), p.maxHeightMm());
        for (PackageItem i : parcelItems) {
            int[] d = sortedDesc(i.getLengthMm(), i.getWidthMm(), i.getHeightMm());
            if (d[0] > cap[0] || d[1] > cap[1] || d[2] > cap[2]) {
                throw new ApiException(ErrorCode.OVER_CAPACITY, "This parcel is bigger than you can carry");
            }
        }
        int carrying = segments.findByPartnerAndStatuses(partnerId, CARRYING).size();
        if (carrying >= p.maxParcels()) {
            throw new ApiException(ErrorCode.OVER_CAPACITY, "You are already carrying as many parcels as you allowed",
                    Map.of("maxParcels", p.maxParcels()));
        }
    }

    private static int[] sortedDesc(int a, int b, int c) {
        int[] v = {a, b, c};
        Arrays.sort(v);
        return new int[] {v[2], v[1], v[0]};
    }

    private boolean hasOpenLegs(UUID shipmentId) {
        return !segments.findByShipmentAndStatuses(shipmentId, EnumSet.of(SegmentStatus.OPEN)).isEmpty();
    }

    private Integer nextLiveSeq(UUID shipmentId, int seq) {
        return segments.findByShipmentAndStatuses(shipmentId, SegmentStatus.LIVE).stream()
                .map(Segment::getSeq).filter(s -> s > seq).min(Integer::compare).orElse(null);
    }

    /** Sequence numbers leave room so a leg can be inserted between two others without renumbering. */
    static int seqBetween(int before, Integer after) {
        if (after == null) {
            return before + Segment.SEQ_STEP;
        }
        int mid = (before + after) / 2;
        if (mid == before) {
            throw ApiException.invalidState("This part of the route has been re-planned too many times; contact support");
        }
        return mid;
    }

    private void record(Shipment shipment, Segment seg, UUID actorId, String actorRole, Cancellation.Kind kind,
                        CancelCommand cmd, Integer minutesBefore, boolean custodyHeld, int penalty, long fee) {
        boolean review = kind == Cancellation.Kind.DP_EMERGENCY;
        Cancellation c = cancellations.save(new Cancellation(shipment.getId(), seg == null ? null : seg.getId(), actorId,
                actorRole, kind, cmd.reasonCode(), cmd.reasonText(), minutesBefore, custodyHeld,
                cmd.location() == null ? null : Geo.point(cmd.location()),
                review ? Cancellation.Status.PENDING_REVIEW : Cancellation.Status.APPROVED, penalty, fee));
        boolean counts = kind == Cancellation.Kind.DP_STANDARD || kind == Cancellation.Kind.DP_LATE
                || kind == Cancellation.Kind.DP_EMERGENCY;
        events.publishEvent(new DeliveryEvents.CancellationRecorded(c.getId(), shipment.getId(),
                seg == null ? null : seg.getId(), seg == null ? null : seg.getPartnerId(), kind.name(), penalty, counts,
                review, shipment.getSenderId()));
    }
}
