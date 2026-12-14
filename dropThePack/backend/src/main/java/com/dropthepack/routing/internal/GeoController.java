package com.dropthepack.routing.internal;

import com.dropthepack.routing.PlacesClient;
import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.geo.PolylineCodec;
import com.dropthepack.shared.security.CurrentUser;
import com.dropthepack.shared.web.RateLimiter;
import java.time.Duration;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Map helpers for the app: place search, place details, pin labels and route previews. */
@RestController
@RequestMapping("/api/v1/geo")
class GeoController {

    private final PlacesClient places;
    private final RoutesClient routes;
    private final RateLimiter limiter;

    GeoController(PlacesClient places, RoutesClient routes, RateLimiter limiter) {
        this.places = places;
        this.routes = routes;
        this.limiter = limiter;
    }

    @GetMapping("/autocomplete")
    List<PlacesClient.PlaceSuggestion> autocomplete(@RequestParam String q,
                                                    @RequestParam(required = false) Double lat,
                                                    @RequestParam(required = false) Double lng,
                                                    @RequestParam(required = false) String session) {
        limiter.check("geo", CurrentUser.id().toString(), 120, Duration.ofMinutes(1));
        LatLng bias = lat != null && lng != null ? new LatLng(lat, lng) : null;
        return places.autocomplete(q, bias, session);
    }

    @GetMapping("/places/{placeId}")
    PlacesClient.Place place(@PathVariable String placeId, @RequestParam(required = false) String session) {
        return places.details(placeId, session);
    }

    @GetMapping("/reverse")
    PlacesClient.PinLabel reverse(@RequestParam double lat, @RequestParam double lng) {
        limiter.check("geo", CurrentUser.id().toString(), 120, Duration.ofMinutes(1));
        return places.reverseGeocode(new LatLng(lat, lng));
    }

    @GetMapping("/route")
    RoutePreview route(@RequestParam double fromLat, @RequestParam double fromLng,
                       @RequestParam double toLat, @RequestParam double toLng,
                       @RequestParam(defaultValue = "DRIVE") TravelMode mode) {
        limiter.check("geo", CurrentUser.id().toString(), 120, Duration.ofMinutes(1));
        RouteResult r = routes.route(new LatLng(fromLat, fromLng), new LatLng(toLat, toLng), mode);
        return new RoutePreview(PolylineCodec.encode(r.path()), r.distanceMeters(), r.duration().toSeconds(),
                r.estimated());
    }

    /** {@code estimated}: no maps provider answered, so the line is straight and not a road to follow. */
    record RoutePreview(String polyline, int distanceMeters, long durationSeconds, boolean estimated) {}
}
