package com.dropthepack.routing.internal;

import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.geo.LatLng;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Offline routing for tests and for running without any maps key: straight lines only. */
@Component
@ConditionalOnProperty(name = "dtp.integrations.routes", havingValue = "fake", matchIfMissing = true)
class FakeRoutesClient implements RoutesClient {

    @Override
    public RouteResult route(LatLng origin, LatLng destination, TravelMode mode) {
        return EstimatedRoute.between(origin, destination, mode);
    }

    @Override
    public boolean knowsRoads() {
        return false;
    }
}
