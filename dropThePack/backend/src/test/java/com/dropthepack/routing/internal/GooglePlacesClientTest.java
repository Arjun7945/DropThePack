package com.dropthepack.routing.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dropthepack.routing.PlacesClient;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.LatLng;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GooglePlacesClientTest {

    private static final LatLng PIN = new LatLng(10.8126, 76.4519);

    private static PlacesClient.PinLabel reverse(String json) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer google = MockRestServiceServer.bindTo(builder).build();
        google.expect(requestTo(containsString("/v4/geocode/location/10.8126"))).andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        DtpProperties props = mock(DtpProperties.class, RETURNS_DEEP_STUBS);
        when(props.google().apiKey()).thenReturn("k");
        when(props.google().regionCode()).thenReturn("in");
        return new GooglePlacesClient(builder, props, Clock.systemUTC()).reverseGeocode(PIN);
    }

    @Test
    void namesAPinByAreaAndTownAndKeepsTheStreetAddress() {
        var pin = reverse("""
                {"results":[
                  {"formattedAddress":"12 Station Rd, Pathiripala, Kerala 678642","addressComponents":[
                    {"longText":"Station Road","types":["route"]}]},
                  {"formattedAddress":"Pathiripala, Kerala","addressComponents":[
                    {"longText":"Mankara","types":["political","sublocality","sublocality_level_1"]},
                    {"longText":"Pathiripala","types":["locality","political"]}]}]}""");
        assertThat(pin.label()).isEqualTo("Mankara, Pathiripala");
        assertThat(pin.address()).isEqualTo("12 Station Rd, Pathiripala, Kerala 678642");
    }

    @Test
    void aPlaceWithoutAnAddressIsNamedByItsCoordinates() {
        var pin = reverse("{\"results\":[]}");
        assertThat(pin.label()).isEqualTo("10.8126, 76.4519");
    }
}
