package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.internal.domain.DeclarationAcceptanceRepository;
import com.dropthepack.delivery.internal.domain.Handover;
import com.dropthepack.delivery.internal.domain.HandoverPhoto;
import com.dropthepack.delivery.internal.domain.HandoverPhotoRepository;
import com.dropthepack.delivery.internal.domain.HandoverRepository;
import com.dropthepack.delivery.internal.domain.HandoverStatus;
import com.dropthepack.delivery.internal.domain.HandoverType;
import com.dropthepack.delivery.internal.domain.PackageItem;
import com.dropthepack.delivery.internal.domain.PackageItemRepository;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentPhotoRepository;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.partner.PartnerProfileCard;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.geo.PolylineCodec;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Builds role-scoped views (architecture doc section 10.3):
 * <ul>
 *   <li>the sender sees everything about their shipment, including every partner's profile;</li>
 *   <li>a partner sees the parcel, their own leg, and the partners they meet; they see the pickup contact
 *       only on the first leg once paid, and the receiver only on the final leg once they hold the parcel;</li>
 *   <li>nobody but the giver ever sees a handover code.</li>
 * </ul>
 */
@Component
public class ViewAssembler {

    private static final Set<ShipmentStatus> PAID = EnumSet.of(ShipmentStatus.ACTIVE, ShipmentStatus.IN_TRANSIT,
            ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERY_FAILED, ShipmentStatus.RETURN_REQUESTED);

    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final HandoverRepository handovers;
    private final HandoverPhotoRepository handoverPhotos;
    private final PackageItemRepository items;
    private final ShipmentPhotoRepository photos;
    private final DeclarationAcceptanceRepository declarations;
    private final PartnerFacade partners;
    private final MediaFacade media;
    private final IdentityFacade identity;
    private final ScheduleService schedule;
    private final FieldCipher cipher;
    private final HandoverCodes codes;
    private final ObjectMapper mapper;

    ViewAssembler(ShipmentRepository shipments, SegmentRepository segments, HandoverRepository handovers,
                  HandoverPhotoRepository handoverPhotos, PackageItemRepository items, ShipmentPhotoRepository photos,
                  DeclarationAcceptanceRepository declarations, PartnerFacade partners, MediaFacade media,
                  IdentityFacade identity, ScheduleService schedule, FieldCipher cipher, HandoverCodes codes, ObjectMapper mapper) {
        this.shipments = shipments;
        this.segments = segments;
        this.handovers = handovers;
        this.handoverPhotos = handoverPhotos;
        this.items = items;
        this.photos = photos;
        this.declarations = declarations;
        this.partners = partners;
        this.media = media;
        this.identity = identity;
        this.schedule = schedule;
        this.cipher = cipher;
        this.codes = codes;
        this.mapper = mapper;
    }

    public Views.ShipmentSummary summary(Shipment s) {
        return new Views.ShipmentSummary(s.getId(), s.getPublicCode(), s.getType(), s.getStatus().name(),
                s.getSpeedTier().name(), s.getPickupLabel(), s.getDropLabel(), s.getTotalPricePaise(), s.getDeliverBy(),
                s.isNeedsReplacement(), s.getCreatedAt());
    }

    /** Full view for the sender (and support staff). */
    public Views.ShipmentDetail detail(Shipment s) {
        List<Segment> legs = segments.findByShipmentIdOrderBySeqAscCreatedAtAsc(s.getId()).stream()
                .filter(seg -> seg.getStatus().isLive() || seg.getStatus() == SegmentStatus.REPLACED)
                .toList();
        List<Handover> hs = handovers.findLive(s.getId());
        Map<UUID, List<HandoverPhoto>> hPhotos = photosByHandover(hs);
        boolean senderGives = !s.isReturn();
        List<Views.HandoverInfo> handoverInfos = hs.stream().map(h -> {
            boolean showCode = senderGives && h.getType() == HandoverType.PICKUP && h.getStatus() == HandoverStatus.CODE_ISSUED;
            return new Views.HandoverInfo(h.getId(), h.getType().name(), h.getStatus().name(), Geo.latLng(h.getPoint()),
                    h.getScheduledAt(), showCode ? codes.reveal(h) : null, showCode ? h.getCodeExpiresAt() : null,
                    h.getCondition() == null ? null : h.getCondition().name(), h.getConditionNotes(),
                    toPhotos(hPhotos.getOrDefault(h.getId(), List.of())), h.getCompletedAt(), h.getDeliveryAttempts(), giver(h, s), taker(h, s));
        }).toList();
        UUID returnId = shipments.findFirstByParentShipmentIdOrderByCreatedAtDesc(s.getId()).map(Shipment::getId).orElse(null);
        boolean cancellable = !s.isReturn() && EnumSet.of(ShipmentStatus.DRAFT, ShipmentStatus.MATCHING,
                ShipmentStatus.AWAITING_PAYMENT, ShipmentStatus.ACTIVE).contains(s.getStatus());
        boolean returnable = !s.isReturn() && returnId == null && EnumSet.of(ShipmentStatus.IN_TRANSIT,
                ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERY_FAILED).contains(s.getStatus());
        return new Views.ShipmentDetail(s.getId(), s.getPublicCode(), s.getType(), s.getStatus().name(),
                s.getSpeedTier().name(),
                new Views.Place(Geo.latLng(s.getPickupPoint()), s.getPickupLabel(), dec(s.getPickupAddressEnc()),
                        s.getPickupContactName(), dec(s.getPickupContactPhoneEnc())),
                new Views.Place(Geo.latLng(s.getDropPoint()), s.getDropLabel(), dec(s.getDropAddressEnc()),
                        dec(s.getReceiverNameEnc()), dec(s.getReceiverPhoneEnc())),
                s.getPreferredPickupAt(), s.getDeliverBy(), s.getMatchDeadline(), s.getPaymentDueBy(), money(s),
                items(s.getId()), shipmentPhotos(s.getId()),
                declarations.findByShipmentId(s.getId()).stream().map(d -> d.getDeclaration().name()).toList(),
                s.getRoute() == null ? null : PolylineCodec.encode(Geo.points(s.getRoute())),
                s.getRouteDistanceM(), s.getRouteDurationS(),
                legs.stream().map(l -> leg(s, l)).toList(), handoverInfos, s.isNeedsReplacement(), s.getParentShipmentId(),
                returnId, delivery(s, hs, legs), s.getCreatedAt(), s.getDeliveredAt(), cancellable, returnable);
    }

    private Views.Delivery delivery(Shipment s, List<Handover> hs, List<Segment> legs) {
        List<Segment> live = legs.stream().filter(l -> l.getStatus().isLive()).toList();
        if (live.isEmpty() || live.getFirst().getPlannedStartAt() == null || live.getLast().getPlannedEndAt() == null) {
            return null;
        }
        Segment last = live.getLast();
        Instant pickedUpAt = hs.stream().filter(h -> h.getType() == HandoverType.PICKUP && h.getStatus().isDone())
                .map(Handover::getCompletedAt).findFirst().orElse(null);
        Instant from = pickedUpAt != null ? pickedUpAt : live.getFirst().getPlannedStartAt();
        long transit = Math.max(60, Duration.between(from, last.getPlannedEndAt()).toSeconds());
        boolean moving = s.getStatus() == ShipmentStatus.IN_TRANSIT || s.getStatus() == ShipmentStatus.OUT_FOR_DELIVERY;
        return new Views.Delivery(pickedUpAt, transit, moving ? schedule.estimatedArrival(s, last) : null,
                moving ? last.getPartnerArrivalAt() : null);
    }

    /** The sender may contact everyone who handles their parcel (storyboard section 6.2). */
    private Views.HandoverParty giver(Handover h, Shipment s) {
        if (h.getFromSegmentId() != null) {
            return partnerParty(h.getFromSegmentId());
        }
        if (h.getGiverUserId() != null && !h.getGiverUserId().equals(s.getSenderId())) {
            PartnerProfileCard card = partners.profileCard(h.getGiverUserId(), null);
            return new Views.HandoverParty("PARTNER", card.fullName(), identity.phone(card.partnerId()), card);
        }
        return new Views.HandoverParty("SENDER", s.getPickupContactName(), dec(s.getPickupContactPhoneEnc()), null);
    }

    private Views.HandoverParty taker(Handover h, Shipment s) {
        if (h.getType() == HandoverType.FINAL) {
            return new Views.HandoverParty("RECEIVER", dec(s.getReceiverNameEnc()), dec(s.getReceiverPhoneEnc()), null);
        }
        return h.getToSegmentId() == null ? null : partnerParty(h.getToSegmentId());
    }

    private Views.HandoverParty partnerParty(UUID segmentId) {
        PartnerProfileCard card = cardOf(segmentId);
        return card == null ? null
                : new Views.HandoverParty("PARTNER", card.fullName(), identity.phone(card.partnerId()), card);
    }

    private Views.Leg leg(Shipment s, Segment seg) {
        PartnerProfileCard card = seg.getPartnerId() == null ? null : partners.profileCard(seg.getPartnerId(), seg.getVehicleId());
        return new Views.Leg(seg.getId(), seg.getSeq(), seg.getStatus().name(), seg.getStartLabel(), seg.getEndLabel(),
                Geo.latLng(seg.getStartPoint()), Geo.latLng(seg.getEndPoint()), seg.getStartFraction(),
                seg.getEndFraction(), seg.isFinal(), seg.isReplacement(), seg.getPlannedStartAt(), seg.getPlannedEndAt(),
                seg.getActualStartAt(), seg.getActualEndAt(), card,
                card == null ? null : identity.phone(card.partnerId()), seg.getBonusPaise(), seg.getRoutePolyline(),
                seg.getDistanceM(), travelSeconds(seg), seg.getPartnerTravelS(), seg.getPartnerArrivalAt(),
                schedule.estimatedArrival(s, seg));
    }

    /** How long the leg takes: its road once someone took it, the planned span while it is open. */
    private static int travelSeconds(Segment seg) {
        if (seg.getEstDurationS() > 0 || seg.getPlannedStartAt() == null || seg.getPlannedEndAt() == null) {
            return seg.getEstDurationS();
        }
        return (int) Duration.between(seg.getPlannedStartAt(), seg.getPlannedEndAt()).toSeconds();
    }

    /** A partner's own leg. */
    public Views.PartnerLeg partnerLeg(Segment seg, Shipment s, UUID viewer, List<LatLng> legPath) {
        List<Handover> hs = handovers.findLive(s.getId());
        Handover in = hs.stream().filter(h -> seg.getId().equals(h.getToSegmentId())).findFirst().orElse(null);
        Handover out = hs.stream().filter(h -> seg.getId().equals(h.getFromSegmentId())).findFirst().orElse(null);
        boolean paid = PAID.contains(s.getStatus()) || s.getStatus() == ShipmentStatus.DELIVERED;
        boolean holding = seg.getStatus() == SegmentStatus.IN_CUSTODY || seg.getStatus() == SegmentStatus.HANDOFF_PENDING;

        Views.PartnerHandover inView = null;
        if (in != null) {
            Views.Person contact = null;
            String address = null;
            PartnerProfileCard counterpart = null;
            if (in.getType() == HandoverType.PICKUP) {
                if (paid) {
                    contact = new Views.Person(s.getPickupContactName(), dec(s.getPickupContactPhoneEnc()));
                    address = dec(s.getPickupAddressEnc());
                }
            } else {
                counterpart = cardOf(in.getFromSegmentId());
            }
            inView = new Views.PartnerHandover(in.getId(), in.getType().name(), in.getStatus().name(), "TAKE",
                    Geo.latLng(in.getPoint()), in.getScheduledAt(), null, null, counterpart, contact, address,
                    in.getCondition() == null ? null : in.getCondition().name(), s.getId(), phoneOf(counterpart, paid));
        }

        Views.PartnerHandover outView = null;
        if (s.getStatus() == ShipmentStatus.RETURN_REQUESTED && holding) {
            // The parcel goes back: this partner hands it to the return's first partner.
            outView = shipments.findFirstByParentShipmentIdOrderByCreatedAtDesc(s.getId())
                    .flatMap(child -> handovers.findLive(child.getId()).stream()
                            .filter(h -> h.getType() == HandoverType.PICKUP).findFirst()
                            .map(h -> giverView(h, cardOf(h.getToSegmentId()), true, child.getId())))
                    .orElse(null);
        } else if (out != null) {
            if (out.getType() == HandoverType.FINAL) {
                boolean reveal = holding && seg.isFinal();
                Views.Person receiver = reveal ? new Views.Person(dec(s.getReceiverNameEnc()), dec(s.getReceiverPhoneEnc())) : null;
                outView = new Views.PartnerHandover(out.getId(), out.getType().name(), out.getStatus().name(), "GIVE",
                        Geo.latLng(out.getPoint()), out.getScheduledAt(), null, null, null, receiver,
                        reveal ? dec(s.getDropAddressEnc()) : null, null, s.getId(), null);
            } else {
                outView = giverView(out, cardOf(out.getToSegmentId()), paid, s.getId());
            }
        }

        boolean own = viewer.equals(seg.getPartnerId());
        return new Views.PartnerLeg(seg.getId(), s.getId(), s.getPublicCode(), s.getType(), s.getStatus().name(),
                s.getSpeedTier().name(), seg.getStatus().name(), seg.isFinal(), seg.isReplacement(), seg.getStartLabel(),
                seg.getEndLabel(), Geo.latLng(seg.getStartPoint()), Geo.latLng(seg.getEndPoint()),
                seg.getStartFraction(), seg.getEndFraction(), legPath == null ? null : PolylineCodec.encode(legPath),
                seg.getDistanceM(), seg.getPlannedStartAt(), seg.getPlannedEndAt(), own ? seg.getEarningPaise() : 0,
                own ? seg.getBonusPaise() : 0, items(s.getId()), shipmentPhotos(s.getId()), inView, outView,
                TravelMode.fromVehicle(partners.vehicle(seg.getVehicleId()).map(v -> v.type()).orElse(null)).name(),
                seg.getEstDurationS(), seg.getPartnerArrivalAt(), schedule.estimatedArrival(s, seg));
    }

    /** Partners who meet see each other's number once the delivery is on. */
    private String phoneOf(PartnerProfileCard counterpart, boolean paid) {
        return counterpart == null || !paid ? null : identity.phone(counterpart.partnerId());
    }

    private Views.PartnerHandover giverView(Handover h, PartnerProfileCard counterpart, boolean paid, UUID shipmentId) {
        boolean showCode = h.getStatus() == HandoverStatus.CODE_ISSUED || h.getStatus() == HandoverStatus.LOCKED;
        return new Views.PartnerHandover(h.getId(), h.getType().name(), h.getStatus().name(), "GIVE",
                Geo.latLng(h.getPoint()), h.getScheduledAt(), showCode ? codes.reveal(h) : null,
                showCode ? h.getCodeExpiresAt() : null, counterpart, null, null,
                h.getCondition() == null ? null : h.getCondition().name(), shipmentId, phoneOf(counterpart, paid));
    }

    private PartnerProfileCard cardOf(UUID segmentId) {
        if (segmentId == null) {
            return null;
        }
        return segments.findById(segmentId)
                .filter(s -> s.getPartnerId() != null)
                .map(s -> partners.profileCard(s.getPartnerId(), s.getVehicleId()))
                .orElse(null);
    }

    public List<Views.Item> items(UUID shipmentId) {
        return items.findByShipmentId(shipmentId).stream().map(ViewAssembler::item).toList();
    }

    public static Views.Item item(PackageItem i) {
        return new Views.Item(i.getId(), i.getCategory().name(), i.getContentBrief(), i.getWeightG(), i.getLengthMm(),
                i.getWidthMm(), i.getHeightMm(), i.getQuantity(), i.getDeclaredValuePaise(), i.isFragile(),
                i.getHandlingNotes());
    }

    public List<Views.Photo> shipmentPhotos(UUID shipmentId) {
        return photos.findByShipment(shipmentId).stream()
                .map(p -> new Views.Photo(p.getMediaId(), "PACKAGE", media.downloadUrl(p.getMediaId())))
                .toList();
    }

    public Views.Money money(Shipment s) {
        Map<String, Object> breakdown = s.getPriceBreakdown() == null ? Map.of()
                : mapper.readValue(s.getPriceBreakdown(), new TypeReference<Map<String, Object>>() {});
        return new Views.Money(s.getDeliveryChargePaise(), s.getPlatformFeePaise(), s.getTotalPricePaise(), breakdown);
    }

    private Map<UUID, List<HandoverPhoto>> photosByHandover(List<Handover> hs) {
        if (hs.isEmpty()) {
            return Map.of();
        }
        return handoverPhotos.findByHandoverIds(hs.stream().map(Handover::getId).toList()).stream()
                .collect(Collectors.groupingBy(HandoverPhoto::getHandoverId));
    }

    private List<Views.Photo> toPhotos(List<HandoverPhoto> list) {
        return list.stream()
                .map(p -> new Views.Photo(p.getMediaId(), p.getKind().name(), media.downloadUrl(p.getMediaId())))
                .toList();
    }

    public List<Views.Photo> handoverPhotos(UUID handoverId) {
        return toPhotos(handoverPhotos.findByHandoverIds(List.of(handoverId)));
    }

    private String dec(byte[] value) {
        return value == null ? null : cipher.decrypt(value);
    }
}
