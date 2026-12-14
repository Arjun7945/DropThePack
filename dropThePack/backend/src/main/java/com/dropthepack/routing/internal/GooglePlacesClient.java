package com.dropthepack.routing.internal;

import com.dropthepack.routing.PlacesClient;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
 * Places API (New) for search and details, Geocoding API v4 for pin labels. Answers are kept in memory for a while,
 * because a demo key allows only 100 calls a day per API. The key never reaches the app.
 */
@Component
@ConditionalOnProperty(name = "dtp.integrations.routes", havingValue = "google")
class GooglePlacesClient implements PlacesClient {

    private static final Logger log = LoggerFactory.getLogger(GooglePlacesClient.class);

    private static final String SEARCH_PAUSED =
            "Place search has reached its limit for now. Tap the map or use your location instead.";

    private final RestClient places;
    private final RestClient geocode;
    private final GoogleQuota searchQuota;
    private final GoogleQuota geocodeQuota;
    private final Cache<String, List<PlaceSuggestion>> searches = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(30)).maximumSize(10_000).build();
    private final Cache<String, Place> placesById = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(6)).maximumSize(10_000).build();
    private final Cache<String, PinLabel> pins = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(6)).maximumSize(10_000).build();
    private final String region;

    GooglePlacesClient(RestClient.Builder builder, DtpProperties props, Clock clock) {
        String apiKey = props.google().apiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("GOOGLE_MAPS_API_KEY is required when DTP_ROUTES_PROVIDER=google");
        }
        this.searchQuota = new GoogleQuota("Places API", clock);
        this.geocodeQuota = new GoogleQuota("Geocoding API", clock);
        this.region = props.google().regionCode() == null ? "in" : props.google().regionCode();
        this.places = builder.clone().baseUrl("https://places.googleapis.com/v1").defaultHeader("X-Goog-Api-Key", apiKey).build();
        this.geocode = builder.clone().baseUrl("https://geocode.googleapis.com/v4").defaultHeader("X-Goog-Api-Key", apiKey)
                .defaultHeader("X-Goog-FieldMask", "results.formattedAddress,results.addressComponents,results.types").build();
    }

    @Override
    public List<PlaceSuggestion> autocomplete(String query, LatLng bias, String sessionToken) {
        // the bias only nudges the order, so a search is the same search anywhere within about 10 km
        String key = query.strip().toLowerCase(Locale.ROOT)
                + (bias == null ? "" : "@%.1f,%.1f".formatted(bias.lat(), bias.lng()));
        List<PlaceSuggestion> known = searches.getIfPresent(key);
        if (known == null) {
            known = search(query, bias, sessionToken);
            searches.put(key, known);
        }
        return known;
    }

    private List<PlaceSuggestion> search(String query, LatLng bias, String sessionToken) {
        requireSearch();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("input", query);
        body.put("includedRegionCodes", List.of(region));
        if (sessionToken != null) {
            body.put("sessionToken", sessionToken);
        }
        if (bias != null) {
            body.put("locationBias", Map.of("circle", Map.of(
                    "center", Map.of("latitude", bias.lat(), "longitude", bias.lng()), "radius", 50000.0)));
        }
        try {
            JsonNode res = places.post().uri("/places:autocomplete").contentType(MediaType.APPLICATION_JSON)
                    .body(body).retrieve().body(JsonNode.class);
            List<PlaceSuggestion> out = new ArrayList<>();
            if (res != null) {
                for (JsonNode s : res.path("suggestions")) {
                    JsonNode p = s.path("placePrediction");
                    if (p.isMissingNode()) {
                        continue;
                    }
                    out.add(new PlaceSuggestion(p.path("placeId").asString(),
                            p.path("structuredFormat").path("mainText").path("text").asString(p.path("text").path("text").asString()),
                            p.path("structuredFormat").path("secondaryText").path("text").asString("")));
                }
            }
            return out;
        } catch (RestClientException e) {
            throw searchFailed("autocomplete", e);
        }
    }

    @Override
    public Place details(String placeId, String sessionToken) {
        Place known = placesById.getIfPresent(placeId);
        if (known == null) {
            known = fetchDetails(placeId, sessionToken);
            placesById.put(placeId, known);
        }
        return known;
    }

    private Place fetchDetails(String placeId, String sessionToken) {
        requireSearch();
        try {
            JsonNode p = places.get()
                    .uri(u -> u.path("/places/{id}").queryParamIfPresent("sessionToken", java.util.Optional.ofNullable(sessionToken)).build(placeId))
                    .header("X-Goog-FieldMask", "id,displayName,formattedAddress,location")
                    .retrieve().body(JsonNode.class);
            if (p == null) {
                throw ApiException.notFound("Place");
            }
            return new Place(p.path("id").asString(), p.path("displayName").path("text").asString(),
                    p.path("formattedAddress").asString(),
                    new LatLng(p.path("location").path("latitude").asDouble(), p.path("location").path("longitude").asDouble()));
        } catch (RestClientException e) {
            throw searchFailed("details", e);
        }
    }

    private void requireSearch() {
        if (searchQuota.paused()) {
            throw new ApiException(ErrorCode.INTEGRATION_ERROR, SEARCH_PAUSED);
        }
    }

    private ApiException searchFailed(String call, RestClientException e) {
        if (e instanceof RestClientResponseException r) {
            searchQuota.refused(r.getStatusCode().value());
            log.warn("Places {} answered HTTP {}", call, r.getStatusCode().value());
        } else {
            log.warn("Places {} failed: {}", call, e.getClass().getSimpleName());
        }
        return new ApiException(ErrorCode.INTEGRATION_ERROR,
                searchQuota.paused() ? SEARCH_PAUSED : "Place search is unavailable. Try again, or tap the map.");
    }

    @Override
    public PinLabel reverseGeocode(LatLng point) {
        String coordinates = "%.4f, %.4f".formatted(point.lat(), point.lng());
        PinLabel known = pins.getIfPresent(coordinates);
        if (known != null) {
            return known;
        }
        PinLabel unnamed = new PinLabel(coordinates, coordinates);
        if (geocodeQuota.paused()) {
            return unnamed;
        }
        try {
            JsonNode res = geocode.get()
                    .uri("/geocode/location/{lat},{lng}", point.lat(), point.lng())
                    .retrieve().body(JsonNode.class);
            JsonNode results = res == null ? null : res.path("results");
            if (results == null || results.isEmpty()) {
                return unnamed;
            }
            String address = results.path(0).path("formattedAddress").asString(coordinates);
            String near = component(results, "sublocality_level_1", "sublocality", "neighborhood");
            String town = component(results, "locality", "administrative_area_level_3");
            String label = near != null && town != null && !near.equals(town) ? near + ", " + town
                    : town != null ? town : near != null ? near : address;
            PinLabel pin = new PinLabel(label, address);
            pins.put(coordinates, pin);
            return pin;
        } catch (RestClientResponseException e) {
            geocodeQuota.refused(e.getStatusCode().value());
            log.warn("Geocoding API answered HTTP {}", e.getStatusCode().value());
            return unnamed;
        } catch (RestClientException e) {
            log.warn("Geocoding API call failed: {}", e.getClass().getSimpleName());
            return unnamed;
        }
    }

    /** The first address component of any of these types, most specific result first. */
    private static String component(JsonNode results, String... types) {
        for (String type : types) {
            for (JsonNode result : results) {
                for (JsonNode c : result.path("addressComponents")) {
                    for (JsonNode t : c.path("types")) {
                        if (type.equals(t.asString())) {
                            return c.path("longText").asString();
                        }
                    }
                }
            }
        }
        return null;
    }
}
