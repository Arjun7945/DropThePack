package com.dropthepack.delivery;

import com.dropthepack.shared.geo.LatLng;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Everything other modules may ask of the delivery core. */
public interface DeliveryFacade {

    /** How a user relates to a shipment; drives every visibility decision. */
    Relation relation(UUID shipmentId, UUID userId);

    /** Amount the payer owes now for {@code kind} (DELIVERY or RETURN_FEE); validates the shipment state. */
    PaymentQuote paymentQuote(UUID shipmentId, UUID payerId, String kind);

    /**
     * Called by the payment module once money is captured. Activates the chain or creates the return.
     * Returns false when the shipment can no longer use the money (expired or cancelled meanwhile), so the
     * caller refunds it.
     */
    boolean onPaymentCaptured(UUID shipmentId, String kind, long amountPaise);

    /** Price figures stored on the shipment (for ledger splits). */
    ShipmentMoney money(UUID shipmentId);

    List<ActiveLeg> activeLegs();

    List<ActiveLeg> activeLegsOf(UUID partnerId);

    /** The legs of one shipment whose partner is on the way to the parcel or carrying it. */
    List<ActiveLeg> activeLegsOfShipment(UUID shipmentId);

    /** Live ETA for a leg from the tracking module; shifts the schedule when the partner runs late. */
    void reportEta(UUID segmentId, Instant eta);

    /** Partners who should hear about an open leg (corridor journeys + live partners nearby). */
    List<UUID> partnersToNotify(UUID segmentId);

    Optional<ReceiverView> receiverView(String trackingToken);

    /** Facts used to validate ratings and incidents. */
    ShipmentFacts facts(UUID shipmentId);

    enum Relation { NONE, SENDER, INTERMEDIATE_DP, FINAL_DP, RETURN_GIVER, STAFF }

    record PaymentQuote(UUID shipmentId, String kind, long amountPaise, String description) {}

    record ShipmentMoney(UUID shipmentId, long deliveryChargePaise, long platformFeePaise, long totalPaise) {}

    /** {@code road} and {@code roadSeconds}: the leg's route and how long it takes; empty and 0 when not known. */
    record ActiveLeg(UUID segmentId, UUID shipmentId, UUID partnerId, String status, LatLng target, Instant due,
                     UUID senderId, List<LatLng> road, int roadSeconds) {}

    record ReceiverView(UUID shipmentId, String publicCode, String status, String senderName, String pickupLabel,
                        String dropLabel, LatLng approxLocation, Instant eta, String finalPartnerFirstName,
                        String finalVehicle, String closingPhotoUrl, Instant deliveredAt, UUID finalPartnerId) {}

    record LegFact(UUID segmentId, int seq, UUID partnerId, String status, boolean isFinal, long earningPaise,
                   long bonusPaise) {}

    record HandoverFact(UUID handoverId, String type, UUID giverId, UUID takerId, String status) {}

    record ShipmentFacts(UUID shipmentId, UUID senderId, String status, List<LegFact> legs,
                         List<HandoverFact> handovers) {}
}
