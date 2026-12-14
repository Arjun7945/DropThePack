package com.dropthepack.routing.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.geo.PolylineCodec;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GoogleRoutesClientTest {

    private static final LatLng A = new LatLng(10.78, 76.65);
    private static final LatLng B = new LatLng(10.77, 76.38);
    private static final String URL = "directions/v2:computeRoutes";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer google = MockRestServiceServer.bindTo(builder).build();

    private GoogleRoutesClient client() {
        DtpProperties props = mock(DtpProperties.class, RETURNS_DEEP_STUBS);
        when(props.google().apiKey()).thenReturn("k");
        return new GoogleRoutesClient(builder, props, Clock.systemUTC());
    }

    private static String road() {
        String line = PolylineCodec.encode(List.of(A, new LatLng(10.80, 76.50), B)).replace("\\", "\\\\");
        return "{\"routes\":[{\"distanceMeters\":36000,\"duration\":\"3600s\",\"polyline\":{\"encodedPolyline\":\"" + line + "\"}}]}";
    }

    @Test
    void followsTheRoadAndAsksOnlyOnce() {
        GoogleRoutesClient routes = client();
        google.expect(requestTo(containsString(URL))).andExpect(content().string(containsString("TWO_WHEELER")))
                .andRespond(withSuccess(road(), MediaType.APPLICATION_JSON));
        var first = routes.route(A, B, TravelMode.TWO_WHEELER);
        assertThat(first.estimated()).isFalse();
        assertThat(first.path()).hasSize(3);
        assertThat(first.duration().toMinutes()).isEqualTo(60);
        assertThat(routes.route(A, B, TravelMode.TWO_WHEELER)).isEqualTo(first);
        google.verify();
    }

    @Test
    void aBicycleFollowsTheRoadAtItsOwnPaceWhereGoogleHasNoCycleRoutes() {
        GoogleRoutesClient routes = client();
        google.expect(requestTo(containsString(URL))).andExpect(content().string(containsString("BICYCLE")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        google.expect(requestTo(containsString(URL))).andExpect(content().string(containsString("DRIVE")))
                .andRespond(withSuccess(road(), MediaType.APPLICATION_JSON));
        var r = routes.route(A, B, TravelMode.BICYCLE);
        assertThat(r.estimated()).isFalse();
        assertThat(r.distanceMeters()).isEqualTo(36000);
        assertThat(r.duration().toMinutes()).isGreaterThan(120);
        google.verify();
    }

    @Test
    void whenTheDailyQuotaIsUsedUpItEstimatesAndStopsAsking() {
        GoogleRoutesClient routes = client();
        google.expect(requestTo(containsString(URL))).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThat(routes.route(A, B, TravelMode.DRIVE).estimated()).isTrue();
        assertThat(routes.route(B, A, TravelMode.DRIVE).estimated()).isTrue(); // a second request would fail the mock
        google.verify();
    }
}
