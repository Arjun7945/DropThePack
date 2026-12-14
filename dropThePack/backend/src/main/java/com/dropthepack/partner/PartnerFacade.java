package com.dropthepack.partner;

import com.dropthepack.shared.geo.LatLng;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PartnerFacade {

    Optional<PartnerSnapshot> find(UUID partnerId);

    /** Throws PARTNER_NOT_APPROVED unless the partner exists and is approved. */
    PartnerSnapshot requireApproved(UUID partnerId);

    Optional<VehicleView> vehicle(UUID vehicleId);

    Optional<JourneyView> journey(UUID journeyId);

    Optional<LastLocation> lastLocation(UUID partnerId);

    PartnerProfileCard profileCard(UUID partnerId, UUID vehicleId);

    void updateLastLocation(UUID partnerId, LatLng point, Integer headingDeg, Float speedMps, Instant recordedAt);

    /** Partners with a planned journey passing within {@code pickupRadiusM} of {@code pickup} that end further along {@code shipmentRoute}. */
    List<JourneyCandidate> journeysAlongCorridor(LatLng pickup, List<LatLng> shipmentRoute, double startFraction,
                                                 double minProgressFraction, LatLng shipmentDrop, int pickupRadiusM,
                                                 Instant windowStart, Instant windowEnd, int totalWeightG, int maxHeightMm);

    /** Partners on duty around a point who can carry a parcel of this size. */
    List<UUID> availablePartnersNear(LatLng point, int radiusM, int totalWeightG, int maxHeightMm);

    void applyRating(UUID partnerId, int stars);

    void adjustReliability(UUID partnerId, int delta, boolean countCancellation, boolean countCompletedLeg);
}
