package com.dropthepack.routing;

import com.dropthepack.shared.geo.LatLng;
import java.time.Duration;
import java.util.List;

/**
 * A route polyline with its road distance and travel time.
 *
 * @param estimated true when no routing provider answered: the path is a straight line and the figures are typical
 *                  values, so the route must not be stored or shown as the road to take
 */
public record RouteResult(List<LatLng> path, int distanceMeters, Duration duration, boolean estimated) {}
