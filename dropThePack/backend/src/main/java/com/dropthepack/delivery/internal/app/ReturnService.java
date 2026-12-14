package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.internal.domain.DeclarationAcceptance;
import com.dropthepack.delivery.internal.domain.DeclarationAcceptanceRepository;
import com.dropthepack.delivery.internal.domain.PackageItem;
import com.dropthepack.delivery.internal.domain.PackageItemRepository;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentPhoto;
import com.dropthepack.delivery.internal.domain.ShipmentPhotoRepository;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.partner.LastLocation;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.SecureCodes;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Sending a parcel back. The sender pays a return fee; a new prepaid RETURN shipment is created from
 * wherever the parcel is now (the partner holding it) to the original pickup address, and relay
 * matching starts again. The original shipment closes as RETURNED once the return is delivered.
 */
@Service
public class ReturnService {

    static final Set<ShipmentStatus> RETURNABLE =
            EnumSet.of(ShipmentStatus.IN_TRANSIT, ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERY_FAILED);
    private static final Duration FRESH_LOCATION = Duration.ofMinutes(15);
    private static final Duration MIN_RETURN_WINDOW = Duration.ofHours(6);

    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final PackageItemRepository items;
    private final ShipmentPhotoRepository photos;
    private final DeclarationAcceptanceRepository declarations;
    private final ChainService chain;
    private final PricingService pricing;
    private final RoutesClient routes;
    private final PartnerFacade partners;
    private final IdentityFacade identity;
    private final FieldCipher cipher;
    private final Timeline timeline;
    private final ApplicationEventPublisher events;
    private final ObjectMapper mapper;
    private final Clock clock;

    ReturnService(ShipmentRepository shipments, SegmentRepository segments, PackageItemRepository items,
                  ShipmentPhotoRepository photos, DeclarationAcceptanceRepository declarations, ChainService chain,
                  PricingService pricing, RoutesClient routes, PartnerFacade partners, IdentityFacade identity,
                  FieldCipher cipher, Timeline timeline, ApplicationEventPublisher events, ObjectMapper mapper,
                  Clock clock) {
        this.shipments = shipments;
        this.segments = segments;
        this.items = items;
        this.photos = photos;
        this.declarations = declarations;
        this.chain = chain;
        this.pricing = pricing;
        this.routes = routes;
        this.partners = partners;
        this.identity = identity;
        this.cipher = cipher;
        this.timeline = timeline;
        this.events = events;
        this.mapper = mapper;
        this.clock = clock;
    }

    public record ReturnQuote(UUID shipmentId, long deliveryChargePaise, long platformFeePaise, long totalPaise,
                              int routeDistanceM, String fromLabel, String toLabel) {}

    private record Plan(Segment custodianLeg, LatLng from, RouteResult route, PricingService.Quote quote,
                        long charge, long fee) {}

    public ReturnQuote quote(Shipment parent) {
        Plan p = plan(parent);
        return new ReturnQuote(parent.getId(), p.charge(), p.fee(), p.charge() + p.fee(), p.route().distanceMeters(),
                "Where your parcel is now", parent.getPickupLabel());
    }

    /** Called with the parent locked, after the return fee was captured. False if a return is no longer possible. */
    public boolean create(Shipment parent, long amountPaidPaise) {
        if (!RETURNABLE.contains(parent.getStatus())
                || shipments.findFirstByParentShipmentIdOrderByCreatedAtDesc(parent.getId()).isPresent()) {
            return false;
        }
        Plan p;
        try {
            p = plan(parent);
        } catch (ApiException e) {
            return false;
        }
        UUID custodianId = p.custodianLeg().getPartnerId();
        UUID senderId = parent.getSenderId();
        Instant now = clock.instant();
        Duration transit = p.quote().expectedTransit();
        Duration window = p.quote().matchingAllowance().plus(transit.multipliedBy(3));
        if (window.compareTo(MIN_RETURN_WINDOW) < 0) {
            window = MIN_RETURN_WINDOW;
        }

        Shipment child = new Shipment(SecureCodes.publicCode(), senderId, parent.getSpeedTier());
        child.markReturnOf(parent.getId(), custodianId);
        String custodianName = identity.find(custodianId).map(u -> u.fullName()).orElse("Delivery partner");
        child.setPickup(Geo.point(p.from()), cipher.encrypt("With " + custodianName + " (delivery partner)"),
                "Delivery partner location", custodianName, cipher.encrypt(identity.phone(custodianId)));
        String senderName = identity.find(senderId).map(u -> u.fullName()).orElse("Sender");
        child.setDrop(parent.getPickupPoint(), parent.getPickupAddressEnc(), parent.getPickupLabel(),
                cipher.encrypt(senderName == null ? "Sender" : senderName), cipher.encrypt(identity.phone(senderId)));
        child.setRoute(Geo.line(p.route().path()), p.route().distanceMeters(), (int) p.route().duration().toSeconds());
        child.setWindow(now, now.plus(window));
        long fee = Math.min(p.fee(), amountPaidPaise);
        child.setPrice(amountPaidPaise - fee, fee, mapper.writeValueAsString(p.quote().breakdown()));
        child.startMatchingAsReturn(now, now.plus(window));
        shipments.saveAndFlush(child);

        for (PackageItem i : items.findByShipmentId(parent.getId())) {
            items.save(i.copyFor(child.getId()));
        }
        for (ShipmentPhoto ph : photos.findByShipment(parent.getId())) {
            photos.save(new ShipmentPhoto(child.getId(), ph.getMediaId(), ph.getSortOrder()));
        }
        for (DeclarationAcceptance d : declarations.findByShipmentId(parent.getId())) {
            declarations.save(new DeclarationAcceptance(child.getId(), d.getDeclaration(), d.getTextVersion(),
                    d.getAcceptedBy(), null));
        }

        List<UUID> released = chain.releaseAfter(parent, p.custodianLeg(), senderId);
        parent.returnRequested();
        chain.openWholeRoute(child);

        timeline.add(parent.getId(), "RETURN_REQUESTED", senderId, "The sender asked for the parcel back (" + child.getPublicCode() + ")");
        timeline.add(child.getId(), "CREATED", senderId, "Return of " + parent.getPublicCode() + ". Looking for partners.");
        released.forEach(pid -> events.publishEvent(new DeliveryEvents.SegmentReleased(parent.getId(), null, pid, senderId, "RETURN")));
        events.publishEvent(new DeliveryEvents.ReturnCreated(parent.getId(), child.getId(), senderId, custodianId));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(parent.getId(), parent.getStatus().name()));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(child.getId(), child.getStatus().name()));
        return true;
    }

    /** The return's first partner collected the parcel: the original custodian's leg is done. */
    public void onReturnPickedUp(Shipment child) {
        Shipment parent = chain.lockShipment(child.getParentShipmentId());
        for (Segment s : segments.findByShipmentAndStatuses(parent.getId(), EnumSet.of(SegmentStatus.IN_CUSTODY))) {
            if (s.getPartnerId().equals(child.getInitialCustodianId())) {
                s.complete(clock.instant());
                timeline.add(parent.getId(), "RETURN_COLLECTED", s.getPartnerId(), "The return partner collected the parcel");
                events.publishEvent(new DeliveryEvents.SegmentCompleted(parent.getId(), s.getId(), s.getPartnerId(),
                        s.getEarningPaise(), s.getBonusPaise(), s.isLateReported()));
            }
        }
    }

    public void onReturnDelivered(Shipment child) {
        Shipment parent = chain.lockShipment(child.getParentShipmentId());
        parent.returned();
        timeline.add(parent.getId(), "RETURNED", null, "The parcel is back with the sender");
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(parent.getId(), parent.getStatus().name()));
    }

    private Plan plan(Shipment parent) {
        if (parent.isReturn() || !RETURNABLE.contains(parent.getStatus())) {
            throw ApiException.invalidState("A return can be requested only while the parcel is on its way");
        }
        if (parent.isNeedsReplacement()) {
            throw ApiException.invalidState("A replacement partner is being found; request the return once they take over");
        }
        Segment holder = segments.findByShipmentAndStatuses(parent.getId(), EnumSet.of(SegmentStatus.IN_CUSTODY))
                .stream().findFirst()
                .orElseThrow(() -> ApiException.invalidState("Nobody is holding the parcel right now"));
        LatLng from = partners.lastLocation(holder.getPartnerId())
                .filter(l -> l.updatedAt() != null && l.updatedAt().isAfter(clock.instant().minus(FRESH_LOCATION)))
                .map(LastLocation::point)
                .orElseGet(() -> holder.isFinal() && parent.getStatus() == ShipmentStatus.DELIVERY_FAILED
                        ? Geo.latLng(parent.getDropPoint()) : Geo.latLng(holder.getStartPoint()));
        RouteResult route = routes.route(from, Geo.latLng(parent.getPickupPoint()), TravelMode.DRIVE);
        int weight = items.findByShipmentId(parent.getId()).stream().mapToInt(PackageItem::totalWeightG).sum();
        PricingService.Quote q = pricing.quote(Math.max(1, route.distanceMeters()), weight, parent.getSpeedTier(), route.duration());
        long charge = Math.round(q.deliveryChargePaise() * pricing.returnMultiplier() / 100.0) * 100;
        return new Plan(holder, from, route, q, charge, q.platformFeePaise());
    }
}
