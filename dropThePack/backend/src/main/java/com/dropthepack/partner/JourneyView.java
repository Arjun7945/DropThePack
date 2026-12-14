package com.dropthepack.partner;

import com.dropthepack.shared.geo.LatLng;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record JourneyView(UUID id, UUID partnerId, UUID vehicleId, String travelMode, LatLng origin,
                          LatLng destination, String originLabel, String destinationLabel, List<LatLng> route,
                          Instant departureAt, Instant arrivalAt, String status) {

    public boolean usable() {
        return "PLANNED".equals(status) || "IN_PROGRESS".equals(status);
    }
}
