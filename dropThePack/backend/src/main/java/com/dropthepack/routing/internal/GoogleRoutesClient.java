package com.dropthepack.routing.internal;

import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.geo.PolylineCodec;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Google Routes API (computeRoutes), cached for 30 minutes per (origin, destination, mode): the same road is asked
 * for when a leg is previewed and again when it is accepted.
 *
 * <p>When Google does not answer (quota used up, outage) the result is an {@linkplain RouteResult#estimated()
 * estimate}, so accepting and delivering parcels keeps working. Estimates are never cached.
 */
@Component
@ConditionalOnProperty(name = "dtp.integrations.routes", havingValue = "google")
class GoogleRoutesClient implements RoutesClient {

    private static final Logger log = LoggerFactory.getLogger(GoogleRoutesClient.class);
    /** Points closer than this to the line between their neighbours are dropped; not visible at street zoom. */
    private static final double SIMPLIFY_METERS = 3;

    private final RestClient http;
    private final GoogleQuota quota;
    private final Cache<String, RouteResult> cache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(30)).maximumSize(50_000).build();

    GoogleRoutesClient(RestClient.Builder builder, DtpProperties props, Clock clock) {
        String key = props.google().apiKey();
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("GOOGLE_MAPS_API_KEY is required when DTP_ROUTES_PROVIDER=google");
        }
        this.quota = new GoogleQuota("Routes API", clock);
        this.http = builder.baseUrl("https://routes.googleapis.com")
                .defaultHeader("X-Goog-Api-Key", key)
                .defaultHeader("X-Goog-FieldMask", "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline")
                .build();
    }

    @Override
    public boolean knowsRoads() {
        return true;
    }

    @Override
    public RouteResult route(LatLng origin, LatLng destination, TravelMode mode) {
        String key = "%.5f,%.5f>%.5f,%.5f:%s".formatted(origin.lat(), origin.lng(), destination.lat(), destination.lng(), mode);
        RouteResult known = cache.getIfPresent(key);
        if (known != null) {
            return known;
        }
        RouteResult found = find(origin, destination, mode);
        if (!found.estimated()) {
            cache.put(key, found);
        }
        return found;
    }

    private RouteResult find(LatLng origin, LatLng destination, TravelMode mode) {
        if (quota.paused()) {
            return EstimatedRoute.between(origin, destination, mode);
        }
        try {
            RouteResult route = fetch(origin, destination, mode);
            if (route != null) {
                return route;
            }
            if (mode != TravelMode.DRIVE) {
                // Google has no bicycle or bus routes in much of India: follow the road at that mode's usual speed
                RouteResult road = route(origin, destination, TravelMode.DRIVE);
                return new RouteResult(road.path(), road.distanceMeters(),
                        EstimatedRoute.travelTime(road.distanceMeters(), mode), road.estimated());
            }
        } catch (RestClientResponseException e) {
            quota.refused(e.getStatusCode().value());
            log.warn("Routes API answered HTTP {}; using an estimate", e.getStatusCode().value());
            return EstimatedRoute.between(origin, destination, mode);
        } catch (RestClientException e) {
            log.warn("Routes API call failed ({}); using an estimate", e.getClass().getSimpleName());
            return EstimatedRoute.between(origin, destination, mode);
        }
        throw new ApiException(ErrorCode.INTEGRATION_ERROR, "No route found between these points");
    }

    /** Null when Google knows no route for this mode. */
    private RouteResult fetch(LatLng origin, LatLng destination, TravelMode mode) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("origin", waypoint(origin));
        body.put("destination", waypoint(destination));
        body.put("travelMode", mode.name());
        if (mode == TravelMode.DRIVE || mode == TravelMode.TWO_WHEELER) {
            body.put("routingPreference", "TRAFFIC_AWARE");
        }
        body.put("polylineQuality", "HIGH_QUALITY");
        body.put("languageCode", "en-IN");
        JsonNode res = http.post().uri("/directions/v2:computeRoutes")
                .contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().body(JsonNode.class);
        JsonNode route = res == null ? null : res.path("routes").path(0);
        if (route == null || route.isMissingNode() || route.path("polyline").path("encodedPolyline").isMissingNode()) {
            return null;
        }
        List<LatLng> path = Geo.simplify(
                PolylineCodec.decode(route.path("polyline").path("encodedPolyline").asString()), SIMPLIFY_METERS);
        if (path.size() < 2) {
            path = List.of(origin, destination);
        }
        String dur = route.path("duration").asString("0s");
        long seconds = Long.parseLong(dur.replace("s", "").split("\\.")[0]);
        return new RouteResult(path, Math.max(1, route.path("distanceMeters").asInt(0)),
                Duration.ofSeconds(Math.max(60, seconds)), false);
    }

    private static Map<String, Object> waypoint(LatLng p) {
        return Map.of("location", Map.of("latLng", Map.of("latitude", p.lat(), "longitude", p.lng())));
    }
}
