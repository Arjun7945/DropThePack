package com.dropthepack.routing.internal;

import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * A route without a routing provider: a straight line with 30 points, a 1.25 road factor and a typical speed per
 * mode. Deterministic, so tests can assert on it.
 */
final class EstimatedRoute {

    static final double ROAD_FACTOR = 1.25;
    private static final int POINTS = 30;

    private EstimatedRoute() {}

    static RouteResult between(LatLng origin, LatLng destination, TravelMode mode) {
        List<LatLng> path = new ArrayList<>(POINTS + 1);
        for (int i = 0; i <= POINTS; i++) {
            double t = (double) i / POINTS;
            path.add(new LatLng(origin.lat() + (destination.lat() - origin.lat()) * t,
                    origin.lng() + (destination.lng() - origin.lng()) * t));
        }
        int meters = Math.max(1, (int) Math.round(Geo.distanceMeters(origin, destination) * ROAD_FACTOR));
        return new RouteResult(path, meters, travelTime(meters, mode), true);
    }

    static Duration travelTime(int meters, TravelMode mode) {
        double kmh = switch (mode) {
            case DRIVE -> 40;
            case TWO_WHEELER -> 35;
            case TRANSIT -> 30;
            case BICYCLE -> 14;
            case WALK -> 5;
        };
        return Duration.ofSeconds(Math.max(60, Math.round(meters / (kmh * 1000 / 3600.0))));
    }
}
