package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.delivery.internal.domain.Handover;
import com.dropthepack.delivery.internal.domain.HandoverPhoto;
import com.dropthepack.delivery.internal.domain.HandoverPhotoRepository;
import com.dropthepack.delivery.internal.domain.HandoverRepository;
import com.dropthepack.delivery.internal.domain.HandoverType;
import com.dropthepack.delivery.internal.domain.PackageItem;
import com.dropthepack.delivery.internal.domain.PackageItemRepository;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.partner.VehicleView;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.Hasher;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.geo.PolylineCodec;
import com.dropthepack.shared.web.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DeliveryFacadeImpl implements DeliveryFacade {

    private static final Set<SegmentStatus> MOVING =
            EnumSet.of(SegmentStatus.CONFIRMED, SegmentStatus.IN_CUSTODY, SegmentStatus.HANDOFF_PENDING);
    /** Smaller changes of a live ETA are not worth writing down. */
    private static final Duration ETA_STEP = Duration.ofMinutes(1);
    private static final Duration FRESH_LOCATION = Duration.ofMinutes(15);

    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final HandoverRepository handovers;
    private final HandoverPhotoRepository handoverPhotos;
    private final PackageItemRepository items;
    private final ChainService chain;
    private final ActivationService activation;
    private final ReturnService returns;
    private final ScheduleService schedule;
    private final AccessPolicy access;
    private final PartnerFacade partners;
    private final IdentityFacade identity;
    private final MediaFacade media;
    private final Hasher hasher;
    private final Timeline timeline;
    private final ApplicationEventPublisher events;
    private final DtpProperties props;
    private final Clock clock;

    DeliveryFacadeImpl(ShipmentRepository shipments, SegmentRepository segments, HandoverRepository handovers,
                       HandoverPhotoRepository handoverPhotos, PackageItemRepository items, ChainService chain,
                       ActivationService activation, ReturnService returns, ScheduleService schedule, AccessPolicy access, PartnerFacade partners,
                       IdentityFacade identity, MediaFacade media, Hasher hasher, Timeline timeline,
                       ApplicationEventPublisher events, DtpProperties props, Clock clock) {
        this.shipments = shipments;
        this.segments = segments;
        this.handovers = handovers;
        this.handoverPhotos = handoverPhotos;
        this.items = items;
        this.chain = chain;
        this.activation = activation;
        this.returns = returns;
        this.schedule = schedule;
        this.access = access;
        this.partners = partners;
        this.identity = identity;
        this.media = media;
        this.hasher = hasher;
        this.timeline = timeline;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Relation relation(UUID shipmentId, UUID userId) {
        return shipments.findById(shipmentId).map(s -> access.relation(s, userId)).orElse(Relation.NONE);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentQuote paymentQuote(UUID shipmentId, UUID payerId, String kind) {
        Shipment s = shipments.findById(shipmentId)
                .filter(x -> x.getSenderId().equals(payerId))
                .orElseThrow(() -> ApiException.notFound("Shipment"));
        return switch (kind) {
            case "DELIVERY" -> {
                if (s.getStatus() != ShipmentStatus.AWAITING_PAYMENT) {
                    throw ApiException.invalidState("This shipment is not waiting for payment");
                }
                yield new PaymentQuote(s.getId(), kind, s.getTotalPricePaise(), "Delivery " + s.getPublicCode());
            }
            case "RETURN_FEE" -> new PaymentQuote(s.getId(), kind, returns.quote(s).totalPaise(), "Return of " + s.getPublicCode());
            default -> throw ApiException.badRequest("Unknown payment kind");
        };
    }

    @Override
    @Transactional
    public boolean onPaymentCaptured(UUID shipmentId, String kind, long amountPaise) {
        Shipment s = chain.lockShipment(shipmentId);
        if ("RETURN_FEE".equals(kind)) {
            return returns.create(s, amountPaise);
        }
        if (s.getStatus() != ShipmentStatus.AWAITING_PAYMENT || amountPaise < s.getTotalPricePaise()) {
            return false;
        }
        activation.activate(s);
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentMoney money(UUID shipmentId) {
        Shipment s = shipments.findById(shipmentId).orElseThrow(() -> ApiException.notFound("Shipment"));
        return new ShipmentMoney(s.getId(), s.getDeliveryChargePaise(), s.getPlatformFeePaise(), s.getTotalPricePaise());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActiveLeg> activeLegs() {
        return segments.findAllByStatuses(MOVING).stream().map(this::activeLeg).flatMap(Optional::stream).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActiveLeg> activeLegsOf(UUID partnerId) {
        return segments.findByPartnerAndStatuses(partnerId, MOVING).stream().map(this::activeLeg)
                .flatMap(Optional::stream).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActiveLeg> activeLegsOfShipment(UUID shipmentId) {
        return segments.findByShipmentAndStatuses(shipmentId, MOVING).stream().map(this::activeLeg)
                .flatMap(Optional::stream).toList();
    }

    private Optional<ActiveLeg> activeLeg(Segment seg) {
        return shipments.findById(seg.getShipmentId())
                .filter(s -> ShipmentStatus.ACTIVE_STATES.contains(s.getStatus()) || s.getStatus() == ShipmentStatus.RETURN_REQUESTED)
                .map(s -> {
                    boolean holding = seg.getStatus() != SegmentStatus.CONFIRMED;
                    return new ActiveLeg(seg.getId(), s.getId(), seg.getPartnerId(), seg.getStatus().name(),
                            Geo.latLng(holding ? seg.getEndPoint() : seg.getStartPoint()),
                            holding ? seg.getPlannedEndAt() : seg.getPlannedStartAt(), s.getSenderId(),
                            seg.getRoutePolyline() == null || !holding ? List.of() : PolylineCodec.decode(seg.getRoutePolyline()),
                            seg.getEstDurationS());
                });
    }

    @Override
    @Transactional
    public void reportEta(UUID segmentId, Instant eta) {
        Segment peek = segments.findById(segmentId).orElse(null);
        if (peek == null || peek.getStatus() != SegmentStatus.IN_CUSTODY || peek.getPlannedEndAt() == null) {
            return;
        }
        boolean moved = peek.getLiveEtaAt() == null
                || Duration.between(peek.getLiveEtaAt(), eta).abs().compareTo(ETA_STEP) >= 0;
        if (!moved && !eta.isAfter(peek.getPlannedEndAt().plus(props.matching().lateGrace()))) {
            return;
        }
        Shipment s = chain.lockShipment(peek.getShipmentId());
        Segment seg = chain.lockSegment(segmentId);
        Instant plannedEnd = seg.getPlannedEndAt();
        if (seg.getStatus() != SegmentStatus.IN_CUSTODY) {
            return;
        }
        seg.setLiveEta(eta);
        if (!eta.isAfter(plannedEnd.plus(props.matching().lateGrace()))) {
            return;
        }
        long delay = Duration.between(plannedEnd, eta).toMinutes();
        seg.schedule(seg.getPlannedStartAt() != null && seg.getPlannedStartAt().isBefore(eta) ? seg.getPlannedStartAt()
                : eta.minusSeconds(60), eta);
        seg.markLate();
        UUID next = segments.findByShipmentAndStatuses(s.getId(), SegmentStatus.LIVE).stream()
                .filter(x -> x.getSeq() > seg.getSeq()).findFirst().map(Segment::getPartnerId).orElse(null);
        schedule.recompute(s);
        timeline.add(s.getId(), "RUNNING_LATE", seg.getPartnerId(), "Running about " + delay + " minutes late");
        events.publishEvent(new DeliveryEvents.PartnerLate(s.getId(), seg.getId(), seg.getPartnerId(), s.getSenderId(),
                next, delay, eta));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> partnersToNotify(UUID segmentId) {
        Segment seg = segments.findById(segmentId).orElse(null);
        if (seg == null || seg.getStatus() != SegmentStatus.OPEN) {
            return List.of();
        }
        Shipment s = shipments.findById(seg.getShipmentId()).orElseThrow();
        var tier = props.matching().forTier(s.getSpeedTier().name());
        Set<UUID> exclude = new LinkedHashSet<>();
        exclude.add(s.getSenderId());
        if (s.getInitialCustodianId() != null) {
            exclude.add(s.getInitialCustodianId());
        }
        segments.findByShipmentAndStatuses(s.getId(), SegmentStatus.LIVE).forEach(x -> {
            if (x.getPartnerId() != null) {
                exclude.add(x.getPartnerId());
            }
        });
        List<PackageItem> parcel = items.findByShipmentId(s.getId());
        int weight = parcel.stream().mapToInt(PackageItem::totalWeightG).sum();
        int height = parcel.stream().mapToInt(i -> Math.min(i.getHeightMm(), Math.min(i.getLengthMm(), i.getWidthMm())))
                .max().orElse(1);
        Instant ready = seg.getPlannedStartAt() != null ? seg.getPlannedStartAt() : clock.instant();
        double minProgress = props.matching().minProgressMeters() / (double) Math.max(1, s.getRouteDistanceM());
        LatLng start = Geo.latLng(seg.getStartPoint());

        Set<UUID> out = new LinkedHashSet<>();
        partners.journeysAlongCorridor(start, Geo.points(s.getRoute()), seg.getStartFraction(), minProgress,
                        Geo.latLng(s.getDropPoint()), tier.pickupRadiusMeters(), ready.minus(Duration.ofHours(2)),
                        ready.plus(tier.matchingAllowance()), weight, height)
                .forEach(c -> out.add(c.partnerId()));
        out.addAll(partners.availablePartnersNear(start, tier.pickupRadiusMeters(), weight, height));
        out.removeAll(exclude);
        return new ArrayList<>(out);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReceiverView> receiverView(String trackingToken) {
        if (trackingToken == null || trackingToken.length() < 16 || trackingToken.length() > 64) {
            return Optional.empty();
        }
        return shipments.findByTrackingTokenHash(hasher.hmac(ActivationService.TRACKING_PURPOSE, trackingToken))
                .map(this::receiverView);
    }

    private ReceiverView receiverView(Shipment s) {
        List<Segment> chainLegs = segments.findByShipmentAndStatuses(s.getId(), SegmentStatus.LIVE);
        Segment last = chainLegs.isEmpty() ? null : chainLegs.getLast();
        Segment holder = chainLegs.stream()
                .filter(x -> x.getStatus() == SegmentStatus.IN_CUSTODY || x.getStatus() == SegmentStatus.HANDOFF_PENDING)
                .findFirst().orElse(null);
        LatLng approx = null;
        if (holder != null && (s.getStatus() == ShipmentStatus.IN_TRANSIT || s.getStatus() == ShipmentStatus.OUT_FOR_DELIVERY)) {
            approx = partners.lastLocation(holder.getPartnerId())
                    .filter(l -> l.updatedAt() != null && l.updatedAt().isAfter(clock.instant().minus(FRESH_LOCATION)))
                    .map(l -> Geo.coarse(l.point())).orElse(null);
        }
        // a time is only promised once the parcel has been picked up
        boolean onTheWay = last != null && EnumSet.of(ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY).contains(s.getStatus());
        String senderName = identity.find(s.getSenderId()).map(u -> firstName(u.fullName())).orElse(null);
        String finalName = null;
        String vehicle = null;
        UUID finalPartner = null;
        if (last != null && last.isFinal() && last.getPartnerId() != null) {
            finalPartner = last.getPartnerId();
            finalName = identity.find(finalPartner).map(u -> firstName(u.fullName())).orElse(null);
            vehicle = last.getVehicleId() == null ? null : partners.vehicle(last.getVehicleId())
                    .map(DeliveryFacadeImpl::describe).orElse(null);
        }
        String photo = null;
        if (s.getStatus() == ShipmentStatus.DELIVERED) {
            photo = handovers.findLive(s.getId()).stream().filter(h -> h.getType() == HandoverType.FINAL).findFirst()
                    .flatMap(h -> handoverPhotos.findByHandoverIds(List.of(h.getId())).stream()
                            .filter(p -> p.getKind() == HandoverPhoto.Kind.CLOSING).reduce((a, b) -> b))
                    .map(p -> media.downloadUrl(p.getMediaId())).orElse(null);
        }
        return new ReceiverView(s.getId(), s.getPublicCode(), s.getStatus().name(), senderName, s.getPickupLabel(),
                s.getDropLabel(), approx, onTheWay ? schedule.estimatedArrival(s, last) : null, finalName, vehicle, photo,
                s.getDeliveredAt(), finalPartner);
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentFacts facts(UUID shipmentId) {
        Shipment s = shipments.findById(shipmentId).orElseThrow(() -> ApiException.notFound("Shipment"));
        List<LegFact> legs = segments.findByShipmentIdOrderBySeqAscCreatedAtAsc(shipmentId).stream()
                .filter(x -> x.getPartnerId() != null)
                .map(x -> new LegFact(x.getId(), x.getSeq(), x.getPartnerId(), x.getStatus().name(), x.isFinal(),
                        x.getEarningPaise(), x.getBonusPaise()))
                .toList();
        List<HandoverFact> hs = handovers.findByShipmentIdOrderByBoundarySeqAsc(shipmentId).stream()
                .map(h -> new HandoverFact(h.getId(), h.getType().name(), giver(h), taker(h), h.getStatus().name()))
                .toList();
        return new ShipmentFacts(s.getId(), s.getSenderId(), s.getStatus().name(), legs, hs);
    }

    private UUID giver(Handover h) {
        if (h.getFromSegmentId() == null) {
            return h.getGiverUserId();
        }
        return segments.findById(h.getFromSegmentId()).map(Segment::getPartnerId).orElse(null);
    }

    private UUID taker(Handover h) {
        return h.getToSegmentId() == null ? null
                : segments.findById(h.getToSegmentId()).map(Segment::getPartnerId).orElse(null);
    }

    private static String firstName(String full) {
        if (full == null || full.isBlank()) {
            return null;
        }
        return full.strip().split("\\s+")[0];
    }

    private static String describe(VehicleView v) {
        String kind = v.type().charAt(0) + v.type().substring(1).toLowerCase();
        return v.color() == null || v.color().isBlank() ? kind : v.color() + " " + kind.toLowerCase();
    }
}
