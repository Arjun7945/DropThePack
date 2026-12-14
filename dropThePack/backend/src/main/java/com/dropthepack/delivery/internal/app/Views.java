package com.dropthepack.delivery.internal.app;

import com.dropthepack.partner.PartnerProfileCard;
import com.dropthepack.shared.geo.LatLng;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read models returned by the delivery API. Each view is assembled for one viewer, so fields the viewer
 * may not see are simply null (see {@link ViewAssembler}).
 */
public final class Views {

    private Views() {}

    public record Place(LatLng location, String label, String address, String contactName, String contactPhone) {}

    public record Money(long deliveryChargePaise, long platformFeePaise, long totalPaise, Map<String, Object> breakdown) {}

    public record Item(UUID id, String category, String contentBrief, int weightG, int lengthMm, int widthMm,
                       int heightMm, int quantity, Long declaredValuePaise, boolean fragile, String handlingNotes) {}

    public record Photo(UUID mediaId, String kind, String url) {}

    public record Leg(UUID segmentId, int seq, String status, String startLabel, String endLabel, LatLng start,
                      LatLng end, double startFraction, double endFraction, boolean isFinal, boolean replacement,
                      Instant plannedStartAt, Instant plannedEndAt, Instant actualStartAt, Instant actualEndAt,
                      PartnerProfileCard partner, String partnerPhone, long bonusPaise, String routePolyline,
                      int distanceM, int travelSeconds, Integer partnerTravelSeconds, Instant partnerArrivalAt,
                      Instant expectedEndAt) {}

    /** Someone at a handover: the sender, a partner (with their profile and vehicle) or the receiver. */
    public record HandoverParty(String role, String name, String phone, PartnerProfileCard partner) {}

    public record HandoverInfo(UUID id, String type, String status, LatLng point, Instant scheduledAt, String code,
                               Instant codeExpiresAt, String condition, String conditionNotes, List<Photo> photos,
                               Instant completedAt, int deliveryAttempts, HandoverParty from,
                               HandoverParty to) {}

    public record ShipmentDetail(UUID id, String publicCode, String type, String status, String speedTier,
                                 Place pickup, Place drop, Instant preferredPickupAt, Instant deliverBy,
                                 Instant matchDeadline, Instant paymentDueBy, Money price, List<Item> items,
                                 List<Photo> photos, List<String> declarations, String routePolyline,
                                 int routeDistanceM, int routeDurationS, List<Leg> legs, List<HandoverInfo> handovers,
                                 boolean needsReplacement, UUID parentShipmentId, UUID returnShipmentId,
                                 Delivery delivery, Instant createdAt, Instant deliveredAt,
                                 boolean cancellable, boolean returnable) {}

    /**
     * When the parcel arrives. Before the first pickup nobody can promise a time, so only the duration is given;
     * from the pickup on there are two arrival times: ours, and the one the final partner gave.
     */
    public record Delivery(Instant pickedUpAt, long transitSeconds, Instant estimatedArrivalAt,
                           Instant partnerArrivalAt) {}

    public record ShipmentSummary(UUID id, String publicCode, String type, String status, String speedTier,
                                  String pickupLabel, String dropLabel, long totalPaise, Instant deliverBy,
                                  boolean needsReplacement, Instant createdAt) {}

    public record Person(String name, String phone) {}

    /** One side of a partner's leg: where the parcel changes hands and with whom. */
    public record PartnerHandover(UUID id, String type, String status, String role, LatLng point, Instant scheduledAt,
                                  String code, Instant codeExpiresAt, PartnerProfileCard counterpart, Person contact,
                                  String address, String condition, UUID shipmentId, String counterpartPhone) {}

    public record PartnerLeg(UUID segmentId, UUID shipmentId, String publicCode, String shipmentType,
                             String shipmentStatus, String speedTier, String status, boolean isFinal, boolean replacement,
                             String startLabel, String endLabel, LatLng start, LatLng end, double startFraction,
                             double endFraction, String legPolyline, int distanceM, Instant plannedStartAt,
                             Instant plannedEndAt, long earningPaise, long bonusPaise, List<Item> items,
                             List<Photo> photos, PartnerHandover handoverIn, PartnerHandover handoverOut,
                             String travelMode, int travelSeconds, Instant partnerArrivalAt, Instant expectedEndAt) {}

    public record LegEstimate(String polyline, int distanceMeters, long travelSeconds, Instant startAt,
                              Instant arrivalAt, boolean estimated) {}

    public record FeedItem(UUID segmentId, UUID shipmentId, String publicCode, String speedTier, boolean urgent,
                           String startLabel, String endLabel, LatLng start, LatLng end, boolean fixedEnd,
                           double startFraction, double endFraction, int distanceToStartM, int legDistanceM,
                           Instant readyAt, long estimatedEarningPaise, long bonusPaise, int totalWeightG,
                           int maxLengthMm, int maxWidthMm, int maxHeightMm, boolean fragile, List<String> categories,
                           String legPolyline) {}

    /**
     * One package on the open board: every new package that still needs a partner, platform-wide,
     * so a partner can browse and pick freely instead of waiting for a nearby match.
     */
    public record BoardItem(FeedItem leg, String pickupLabel, String dropLabel, int routeDistanceM, int itemCount,
                            Instant postedAt, boolean fitsVehicle, Integer distanceFromMeM, String coverPhotoUrl) {}

    public record LegPreview(FeedItem leg, LatLng suggestedDrop, String suggestedDropLabel, double suggestedFraction,
                             boolean wholeLeg, long estimatedEarningPaise, List<Photo> photos, List<Item> items) {}

    public record TimelineEntry(long id, String type, String message, UUID actorId, Instant at) {}
}
