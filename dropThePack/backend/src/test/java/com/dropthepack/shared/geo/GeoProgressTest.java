package com.dropthepack.shared.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class GeoProgressTest {

    /** East, then back west 1 km further north: a straight-line estimate would be badly wrong here. */
    private static final List<LatLng> ROAD = List.of(new LatLng(10.0, 76.0), new LatLng(10.0, 76.1), new LatLng(10.01, 76.1),
            new LatLng(10.01, 76.0));

    @Test
    void measuresWhatIsLeftAlongTheRoad() {
        assertThat(Geo.progress(ROAD, ROAD.getFirst()).remainingFraction()).isCloseTo(1.0, within(0.001));
        assertThat(Geo.progress(ROAD, ROAD.getLast()).remainingFraction()).isCloseTo(0.0, within(0.001));
        assertThat(Geo.progress(ROAD, new LatLng(10.005, 76.1)).remainingFraction()).isCloseTo(0.5, within(0.001));
    }

    @Test
    void tellsHowFarOffTheRoadSomeoneIs() {
        assertThat(Geo.progress(ROAD, new LatLng(9.99, 76.05)).offPathMeters()).isCloseTo(1112.0, within(15.0));
    }

    @Test
    void simplifyingKeepsTheEndsAndTheBends() {
        var dense = List.of(new LatLng(10.0, 76.0), new LatLng(10.0, 76.05), new LatLng(10.0, 76.1), new LatLng(10.01, 76.1));
        assertThat(Geo.simplify(dense, 5.0)).containsExactly(dense.get(0), dense.get(2), dense.get(3));
    }
}
