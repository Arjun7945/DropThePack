package com.dropthepack.routing;

import com.dropthepack.shared.geo.LatLng;

public interface RoutesClient {

    RouteResult route(LatLng origin, LatLng destination, TravelMode mode);

    /** Whether this client knows real roads (false for the offline one, which only draws straight lines). */
    boolean knowsRoads();
}
