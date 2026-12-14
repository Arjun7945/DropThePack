package com.dropthepack.routing.internal;

import com.dropthepack.routing.PlacesClient;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Offline place search over a small list of Kerala towns used in the storyboard and demos. */
@Component
@ConditionalOnProperty(name = "dtp.integrations.routes", havingValue = "fake", matchIfMissing = true)
class FakePlacesClient implements PlacesClient {

    private static final List<Place> TOWNS = List.of(
            new Place("fake-palakkad", "Palakkad", "Palakkad, Kerala", new LatLng(10.7867, 76.6548)),
            new Place("fake-pathiripala", "Pathiripala", "Pathiripala, Palakkad, Kerala", new LatLng(10.8126, 76.4519)),
            new Place("fake-ottapalam", "Ottapalam", "Ottapalam, Palakkad, Kerala", new LatLng(10.7700, 76.3770)),
            new Place("fake-shornur", "Shornur", "Shoranur, Palakkad, Kerala", new LatLng(10.7600, 76.2700)),
            new Place("fake-thrissur", "Thrissur", "Thrissur, Kerala", new LatLng(10.5276, 76.2144)),
            new Place("fake-kochi", "Kochi", "Kochi, Ernakulam, Kerala", new LatLng(9.9312, 76.2673)),
            new Place("fake-kozhikode", "Kozhikode", "Kozhikode, Kerala", new LatLng(11.2588, 75.7804)),
            new Place("fake-chittur", "Chittur", "Chittur, Palakkad, Kerala", new LatLng(10.6990, 76.7470)),
            new Place("fake-alathur", "Alathur", "Alathur, Palakkad, Kerala", new LatLng(10.6480, 76.5383)),
            new Place("fake-mannarkkad", "Mannarkkad", "Mannarkkad, Palakkad, Kerala", new LatLng(10.9930, 76.4610)),
            new Place("fake-malappuram", "Malappuram", "Malappuram, Kerala", new LatLng(11.0510, 76.0711)),
            new Place("fake-kannur", "Kannur", "Kannur, Kerala", new LatLng(11.8745, 75.3704)),
            new Place("fake-kottayam", "Kottayam", "Kottayam, Kerala", new LatLng(9.5916, 76.5222)),
            new Place("fake-trivandrum", "Thiruvananthapuram", "Thiruvananthapuram, Kerala", new LatLng(8.5241, 76.9366)));

    @Override
    public List<PlaceSuggestion> autocomplete(String query, LatLng bias, String sessionToken) {
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT).trim();
        // A full address ("Thenur Post, Palakkad, Kerala") finds the towns it names; the state alone matches nothing.
        List<String> words = Arrays.stream(q.split("[^\\p{L}]+")).filter(w -> w.length() >= 3 && !w.equals("kerala")).toList();
        return TOWNS.stream()
                .filter(t -> {
                    String name = t.name().toLowerCase(Locale.ROOT);
                    return q.isEmpty() || name.contains(q) || words.stream().anyMatch(name::startsWith);
                })
                .map(t -> new PlaceSuggestion(t.placeId(), t.name(), t.address()))
                .toList();
    }

    @Override
    public Place details(String placeId, String sessionToken) {
        return TOWNS.stream().filter(t -> t.placeId().equals(placeId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Place"));
    }

    @Override
    public PinLabel reverseGeocode(LatLng point) {
        Place nearest = TOWNS.get(0);
        double best = Double.MAX_VALUE;
        for (Place t : TOWNS) {
            double d = com.dropthepack.shared.geo.Geo.distanceMeters(point, t.location());
            if (d < best) {
                best = d;
                nearest = t;
            }
        }
        String label = best < 5000 ? nearest.name() : "Near " + nearest.name();
        return new PinLabel(label, label);
    }
}
