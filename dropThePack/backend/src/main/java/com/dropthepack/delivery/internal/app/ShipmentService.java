package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.internal.domain.Cancellation;
import com.dropthepack.delivery.internal.domain.CancellationRepository;
import com.dropthepack.delivery.internal.domain.Declaration;
import com.dropthepack.delivery.internal.domain.DeclarationAcceptance;
import com.dropthepack.delivery.internal.domain.DeclarationAcceptanceRepository;
import com.dropthepack.delivery.internal.domain.PackageCategory;
import com.dropthepack.delivery.internal.domain.PackageItem;
import com.dropthepack.delivery.internal.domain.PackageItemRepository;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentEventRepository;
import com.dropthepack.delivery.internal.domain.ShipmentPhoto;
import com.dropthepack.delivery.internal.domain.ShipmentPhotoRepository;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.delivery.internal.domain.SpeedTier;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.media.MediaPurpose;
import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.PhoneNumbers;
import com.dropthepack.shared.crypto.SecureCodes;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import com.dropthepack.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** The sender's side: drafting a shipment, quoting, photos, declarations, publishing and cancelling. */
@Service
public class ShipmentService {

    private static final int MAX_PHOTOS = 5;
    private static final int MIN_ROUTE_METERS = 500;
    private static final Duration MIN_MATCHING_TIME = Duration.ofMinutes(5);
    private static final Set<ShipmentStatus> CURRENT = EnumSet.of(ShipmentStatus.DRAFT, ShipmentStatus.MATCHING,
            ShipmentStatus.AWAITING_PAYMENT, ShipmentStatus.ACTIVE, ShipmentStatus.IN_TRANSIT,
            ShipmentStatus.OUT_FOR_DELIVERY, ShipmentStatus.DELIVERY_FAILED, ShipmentStatus.RETURN_REQUESTED);
    private static final Set<ShipmentStatus> PAST = EnumSet.complementOf(EnumSet.copyOf(CURRENT));

    private final ShipmentRepository shipments;
    private final PackageItemRepository items;
    private final ShipmentPhotoRepository photos;
    private final DeclarationAcceptanceRepository declarations;
    private final CancellationRepository cancellations;
    private final ShipmentEventRepository shipmentEvents;
    private final ChainService chain;
    private final ReturnService returns;
    private final PricingService pricing;
    private final ScheduleService schedule;
    private final AccessPolicy access;
    private final ViewAssembler views;
    private final RoutesClient routes;
    private final IdentityFacade identity;
    private final MediaFacade media;
    private final FieldCipher cipher;
    private final Timeline timeline;
    private final ApplicationEventPublisher events;
    private final ObjectMapper mapper;
    private final DtpProperties props;
    private final Clock clock;

    ShipmentService(ShipmentRepository shipments, PackageItemRepository items, ShipmentPhotoRepository photos,
                    DeclarationAcceptanceRepository declarations, CancellationRepository cancellations,
                    ShipmentEventRepository shipmentEvents, ChainService chain, ReturnService returns, PricingService pricing,
                    ScheduleService schedule, AccessPolicy access, ViewAssembler views, RoutesClient routes,
                    IdentityFacade identity, MediaFacade media, FieldCipher cipher, Timeline timeline,
                    ApplicationEventPublisher events, ObjectMapper mapper, DtpProperties props, Clock clock) {
        this.shipments = shipments;
        this.items = items;
        this.photos = photos;
        this.declarations = declarations;
        this.cancellations = cancellations;
        this.shipmentEvents = shipmentEvents;
        this.chain = chain;
        this.returns = returns;
        this.pricing = pricing;
        this.schedule = schedule;
        this.access = access;
        this.views = views;
        this.routes = routes;
        this.identity = identity;
        this.media = media;
        this.cipher = cipher;
        this.timeline = timeline;
        this.events = events;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    // ================================================================ inputs

    public record PlaceInput(@NotNull @Valid LatLng location,
                             @NotBlank @Size(max = 300) String address,
                             @Size(max = 120) String label,
                             @NotBlank @Size(max = 120) String contactName,
                             @NotBlank @Size(max = 20) String contactPhone) {}

    public record ItemInput(@NotNull PackageCategory category,
                            @NotBlank @Size(min = 10, max = 500) String contentBrief,
                            @Min(1) @Max(30000) int weightG,
                            @Min(1) @Max(2000) int lengthMm,
                            @Min(1) @Max(2000) int widthMm,
                            @Min(1) @Max(2000) int heightMm,
                            @Min(1) @Max(20) int quantity,
                            @PositiveOrZero Long declaredValuePaise,
                            boolean fragile,
                            @Size(max = 300) String handlingNotes) {}

    public record DraftInput(@NotNull SpeedTier speedTier,
                             @NotNull @Valid PlaceInput pickup,
                             @NotNull @Valid PlaceInput drop,
                             @NotNull Instant preferredPickupAt,
                             @NotNull Instant deliverBy,
                             @NotEmpty @Size(max = 10) List<@Valid ItemInput> items) {}

    public record QuoteInput(@NotNull @Valid LatLng pickup,
                             @NotNull @Valid LatLng drop,
                             @Min(1) @Max(300000) int totalWeightG) {}

    public record TierQuote(String tier, long deliveryChargePaise, long platformFeePaise, long totalPaise,
                            long expectedTransitMinutes, Map<String, Object> breakdown) {}

    public record QuoteResult(int routeDistanceM, int routeDurationS, String routePolyline, List<TierQuote> tiers) {}

    public record DeclarationInput(@NotEmpty List<Declaration> accepted, @NotBlank String textVersion) {}

    public record CancelResult(UUID shipmentId, String status, boolean refundDue, long cancellationFeePaise) {}

    // ================================================================ quote

    public QuoteResult quote(QuoteInput in) {
        RouteResult route = route(in.pickup(), in.drop());
        List<TierQuote> tiers = Arrays.stream(SpeedTier.values()).map(t -> {
            PricingService.Quote q = pricing.quote(route.distanceMeters(), in.totalWeightG(), t, route.duration());
            return new TierQuote(t.name(), q.deliveryChargePaise(), q.platformFeePaise(), q.totalPaise(),
                    q.expectedTransit().toMinutes(), q.breakdown());
        }).toList();
        return new QuoteResult(route.distanceMeters(), (int) route.duration().toSeconds(),
                com.dropthepack.shared.geo.PolylineCodec.encode(route.path()), tiers);
    }

    // ================================================================ draft

    @Transactional
    public Views.ShipmentDetail createDraft(UUID senderId, DraftInput in) {
        requireKyc(senderId);
        Shipment s = new Shipment(SecureCodes.publicCode(), senderId, in.speedTier());
        applyDraft(s, in);
        shipments.saveAndFlush(s);
        saveItems(s, in.items());
        timeline.add(s.getId(), "CREATED", senderId, "Shipment drafted");
        return views.detail(s);
    }

    @Transactional
    public Views.ShipmentDetail updateDraft(UUID senderId, UUID shipmentId, DraftInput in) {
        Shipment s = ownDraft(senderId, shipmentId);
        s.setSpeedTier(in.speedTier());
        applyDraft(s, in);
        items.deleteByShipmentId(s.getId());
        items.flush();
        saveItems(s, in.items());
        return views.detail(s);
    }

    private void applyDraft(Shipment s, DraftInput in) {
        Instant now = clock.instant();
        if (in.preferredPickupAt().isBefore(now.minus(Duration.ofMinutes(5)))) {
            throw ApiException.badRequest("The pickup time is in the past");
        }
        if (!in.deliverBy().isAfter(in.preferredPickupAt())) {
            throw ApiException.badRequest("The delivery deadline must be after the pickup time");
        }
        String pickupPhone = PhoneNumbers.normalize(in.pickup().contactPhone());
        String receiverPhone = PhoneNumbers.normalize(in.drop().contactPhone());
        RouteResult route = route(in.pickup().location(), in.drop().location());
        int weight = in.items().stream().mapToInt(i -> i.weightG() * i.quantity()).sum();
        if (weight > 30_000) {
            throw ApiException.badRequest("A parcel can weigh at most 30 kg");
        }
        PricingService.Quote q = pricing.quote(route.distanceMeters(), weight, in.speedTier(), route.duration());

        s.setPickup(Geo.point(in.pickup().location()), cipher.encrypt(in.pickup().address().strip()),
                label(in.pickup()), in.pickup().contactName().strip(), cipher.encrypt(pickupPhone));
        s.setDrop(Geo.point(in.drop().location()), cipher.encrypt(in.drop().address().strip()), label(in.drop()),
                cipher.encrypt(in.drop().contactName().strip()), cipher.encrypt(receiverPhone));
        s.setRoute(Geo.line(route.path()), route.distanceMeters(), (int) route.duration().toSeconds());
        s.setWindow(in.preferredPickupAt(), in.deliverBy());
        s.setPrice(q.deliveryChargePaise(), q.platformFeePaise(), mapper.writeValueAsString(q.breakdown()));
    }

    private void saveItems(Shipment s, List<ItemInput> list) {
        List<PackageItem> rows = list.stream().map(i -> new PackageItem(s.getId(), i.category(), i.contentBrief().strip(),
                i.weightG(), i.lengthMm(), i.widthMm(), i.heightMm(), i.quantity(), i.declaredValuePaise(), i.fragile(),
                i.handlingNotes() == null ? null : i.handlingNotes().strip())).toList();
        items.saveAll(rows);
    }

    private static String label(PlaceInput p) {
        if (p.label() != null && !p.label().isBlank()) {
            return p.label().strip();
        }
        String a = p.address().strip();
        return a.length() > 120 ? a.substring(0, 120) : a;
    }

    private RouteResult route(LatLng from, LatLng to) {
        RouteResult route = routes.route(from, to, TravelMode.DRIVE);
        if (route.distanceMeters() < MIN_ROUTE_METERS || route.path().size() < 2) {
            throw ApiException.badRequest("Pickup and drop are too close for a relay delivery");
        }
        return route;
    }

    // ================================================================ photos and declarations

    @Transactional
    public Views.ShipmentDetail addPhoto(UUID senderId, UUID shipmentId, UUID mediaId) {
        Shipment s = ownDraft(senderId, shipmentId);
        media.requireUploaded(mediaId, senderId, MediaPurpose.PACKAGE);
        List<ShipmentPhoto> existing = photos.findByShipment(shipmentId);
        if (existing.stream().noneMatch(p -> p.getMediaId().equals(mediaId))) {
            if (existing.size() >= MAX_PHOTOS) {
                throw ApiException.badRequest("At most " + MAX_PHOTOS + " photos");
            }
            photos.save(new ShipmentPhoto(shipmentId, mediaId, existing.size()));
        }
        return views.detail(s);
    }

    @Transactional
    public Views.ShipmentDetail removePhoto(UUID senderId, UUID shipmentId, UUID mediaId) {
        Shipment s = ownDraft(senderId, shipmentId);
        photos.deleteById(new ShipmentPhoto.Key(shipmentId, mediaId));
        return views.detail(s);
    }

    @Transactional
    public Views.ShipmentDetail acceptDeclarations(UUID senderId, UUID shipmentId, DeclarationInput in, String ip) {
        Shipment s = ownDraft(senderId, shipmentId);
        if (!Declaration.CURRENT_TEXT_VERSION.equals(in.textVersion())) {
            throw new ApiException(ErrorCode.DECLARATIONS_REQUIRED, "The declaration text has changed; please read it again",
                    Map.of("currentVersion", Declaration.CURRENT_TEXT_VERSION));
        }
        List<Declaration> already = declarations.findByShipmentId(shipmentId).stream()
                .filter(d -> Declaration.CURRENT_TEXT_VERSION.equals(d.getTextVersion()))
                .map(DeclarationAcceptance::getDeclaration).toList();
        for (Declaration d : EnumSet.copyOf(in.accepted())) {
            if (!already.contains(d)) {
                declarations.save(new DeclarationAcceptance(shipmentId, d, in.textVersion(), senderId, ip));
            }
        }
        return views.detail(s);
    }

    // ================================================================ publish

    @Transactional
    public Views.ShipmentDetail publish(UUID senderId, UUID shipmentId) {
        requireKyc(senderId);
        Shipment s = chain.lockShipment(shipmentId);
        if (!s.getSenderId().equals(senderId)) {
            throw ApiException.notFound("Shipment");
        }
        if (s.getStatus() != ShipmentStatus.DRAFT) {
            throw ApiException.invalidState("This shipment is already published");
        }
        if (photos.findByShipment(shipmentId).isEmpty()) {
            throw new ApiException(ErrorCode.PHOTO_REQUIRED, "Add at least one photo of the parcel");
        }
        Set<Declaration> accepted = EnumSet.noneOf(Declaration.class);
        declarations.findByShipmentId(shipmentId).stream()
                .filter(d -> Declaration.CURRENT_TEXT_VERSION.equals(d.getTextVersion()))
                .forEach(d -> accepted.add(d.getDeclaration()));
        if (!accepted.containsAll(EnumSet.allOf(Declaration.class))) {
            throw new ApiException(ErrorCode.DECLARATIONS_REQUIRED, "Accept both declarations before publishing",
                    Map.of("currentVersion", Declaration.CURRENT_TEXT_VERSION));
        }
        int weight = items.findByShipmentId(shipmentId).stream().mapToInt(PackageItem::totalWeightG).sum();
        PricingService.Quote q = pricing.quote(s.getRouteDistanceM(), weight, s.getSpeedTier(),
                Duration.ofSeconds(s.getRouteDurationS()));
        Instant now = clock.instant();
        Instant latestStart = s.getDeliverBy().minus(q.expectedTransit());
        Instant deadline = now.plus(q.matchingAllowance());
        if (deadline.isAfter(latestStart)) {
            deadline = latestStart;
        }
        if (schedule.chainStart(s).isAfter(latestStart) || deadline.isBefore(now.plus(MIN_MATCHING_TIME))) {
            throw new ApiException(ErrorCode.TIMING_NOT_FEASIBLE,
                    "There is not enough time to deliver before the deadline. Choose a later deadline or a faster tier.",
                    Map.of("expectedTransitMinutes", q.expectedTransit().toMinutes()));
        }
        s.publish(now, deadline);
        shipments.flush();
        chain.openWholeRoute(s);
        timeline.add(s.getId(), "PUBLISHED", senderId, "Looking for delivery partners");
        events.publishEvent(new DeliveryEvents.ShipmentPublished(s.getId(), senderId, s.getPublicCode()));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(s.getId(), s.getStatus().name()));
        return views.detail(s);
    }

    // ================================================================ cancel

    @Transactional
    public CancelResult cancel(UUID senderId, UUID shipmentId, String reason) {
        Shipment s = chain.lockShipment(shipmentId);
        if (!s.getSenderId().equals(senderId)) {
            throw ApiException.notFound("Shipment");
        }
        if (s.isReturn()) {
            throw ApiException.invalidState("A return cannot be cancelled: a partner is holding your parcel");
        }
        boolean paid = s.getStatus() == ShipmentStatus.ACTIVE;
        long fee = paid ? Math.min(pricing.cancelAfterActiveFee(), s.getTotalPricePaise()) : 0;
        List<UUID> released = chain.dissolve(s);
        s.cancel();
        cancellations.save(new Cancellation(s.getId(), null, senderId, "SENDER", Cancellation.Kind.SENDER_CANCEL,
                "SENDER_CANCEL", reason, null, false, null, Cancellation.Status.APPROVED, 0, fee));
        timeline.add(s.getId(), "CANCELLED", senderId, "Cancelled by the sender");
        events.publishEvent(new DeliveryEvents.ShipmentCancelled(s.getId(), senderId, paid, fee, released));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(s.getId(), s.getStatus().name()));
        return new CancelResult(s.getId(), s.getStatus().name(), paid, fee);
    }

    // ================================================================ reads

    @Transactional(readOnly = true)
    public PageResponse<Views.ShipmentSummary> list(UUID senderId, String scope, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)));
        var result = switch (scope == null ? "all" : scope) {
            case "current" -> shipments.findBySenderIdAndStatusInOrderByCreatedAtDesc(senderId, CURRENT, pr);
            case "past" -> shipments.findBySenderIdAndStatusInOrderByCreatedAtDesc(senderId, PAST, pr);
            default -> shipments.findBySenderIdOrderByCreatedAtDesc(senderId, pr);
        };
        return PageResponse.of(result, views::summary);
    }

    @Transactional(readOnly = true)
    public Views.ShipmentDetail get(UUID userId, UUID shipmentId) {
        return views.detail(access.requireSenderOrStaff(shipmentId, userId));
    }

    @Transactional(readOnly = true)
    public List<Views.TimelineEntry> timeline(UUID userId, UUID shipmentId) {
        access.requireSenderOrStaff(shipmentId, userId);
        List<Views.TimelineEntry> out = new ArrayList<>();
        shipmentEvents.findByShipmentIdOrderByIdAsc(shipmentId).forEach(e -> out.add(
                new Views.TimelineEntry(e.getId(), e.getType(), e.getMessage(), e.getActorId(), e.getCreatedAt())));
        return out;
    }

    @Transactional(readOnly = true)
    public ReturnService.ReturnQuote returnQuote(UUID senderId, UUID shipmentId) {
        Shipment s = shipments.findById(shipmentId)
                .filter(x -> x.getSenderId().equals(senderId))
                .orElseThrow(() -> ApiException.notFound("Shipment"));
        return returns.quote(s);
    }

    // ================================================================ helpers

    private Shipment ownDraft(UUID senderId, UUID shipmentId) {
        Shipment s = shipments.findById(shipmentId)
                .filter(x -> x.getSenderId().equals(senderId))
                .orElseThrow(() -> ApiException.notFound("Shipment"));
        if (s.getStatus() != ShipmentStatus.DRAFT) {
            throw ApiException.invalidState("Only a draft can be changed");
        }
        return s;
    }

    private void requireKyc(UUID senderId) {
        if (props.rules().kycRequiredForSender() && !identity.get(senderId).kycVerified()) {
            throw new ApiException(ErrorCode.KYC_REQUIRED, "Verify your identity before sending a parcel");
        }
    }
}
