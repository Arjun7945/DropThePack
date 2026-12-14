package com.dropthepack.routing;

import com.dropthepack.shared.geo.LatLng;
import java.util.List;

public interface PlacesClient {

    List<PlaceSuggestion> autocomplete(String query, LatLng bias, String sessionToken);

    Place details(String placeId, String sessionToken);

    /** Names a pin: a short label (locality) and the fullest address known for it. */
    PinLabel reverseGeocode(LatLng point);

    /** {@code label} e.g. "Pathiripala, Palakkad"; {@code address} e.g. "12 Station Rd, Pathiripala, Kerala 678642". */
    record PinLabel(String label, String address) {}

    record PlaceSuggestion(String placeId, String primaryText, String secondaryText) {}

    record Place(String placeId, String name, String address, LatLng location) {}
}
