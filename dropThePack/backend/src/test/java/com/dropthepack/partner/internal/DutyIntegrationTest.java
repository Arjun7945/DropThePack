package com.dropthepack.partner.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dropthepack.AbstractIntegrationTest;
import com.dropthepack.TestData;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class DutyIntegrationTest extends AbstractIntegrationTest {

    private static final LatLng KOLLAM = new LatLng(8.8932, 76.6141);
    private static final LatLng KANNUR = new LatLng(11.8745, 75.3704);

    @Autowired PartnerService partners;
    @Autowired TestData data;
    @Autowired JdbcTemplate jdbc;

    private boolean alertedAt(LatLng point, UUID partner) {
        return partners.availablePartnersNear(point, 5_000, 1_000, 100).contains(partner);
    }

    private void idle(UUID partner, String interval) {
        jdbc.update("UPDATE partner_last_location SET duty_seen_at = now() - ?::interval, updated_at = now() - ?::interval "
                + "WHERE partner_id = ?", interval, interval, partner);
    }

    @Test
    void anAvailablePartnerKeepsGettingParcelsUntilTheySwitchOff() {
        UUID p = data.partner("On Duty")[0];
        partners.setAvailability(p, true, KOLLAM, null);
        idle(p, "2 hours"); // used to stop matching silently after ten minutes
        assertThat(alertedAt(KOLLAM, p)).isTrue();
        assertThat(partners.setAvailability(p, false, null, null).available()).isFalse();
        assertThat(alertedAt(KOLLAM, p)).isFalse();
    }

    @Test
    void aPartnerCanWorkAroundAChosenPlace() {
        UUID p = data.partner("Elsewhere")[0];
        partners.setAvailability(p, true, KOLLAM, null);
        var duty = partners.setAvailability(p, true, KANNUR, "Kannur");
        assertThat(duty.dutyLabel()).isEqualTo("Kannur");
        assertThat(alertedAt(KANNUR, p)).isTrue();
        assertThat(alertedAt(KOLLAM, p)).isFalse();
        partners.stillOnDuty(p, KOLLAM); // live position updates do not move the chosen place
        assertThat(alertedAt(KANNUR, p)).isTrue();
    }

    @Test
    void offDutyAlwaysWorksAndGoingOnDutyNeedsAPlace() {
        UUID p = data.partner("No Location")[0];
        assertThat(partners.setAvailability(p, false, null, null).available()).isFalse();
        assertThatThrownBy(() -> partners.setAvailability(p, true, null, null)).isInstanceOf(ApiException.class);
        assertThat(partners.stillOnDuty(p, KOLLAM).available()).isFalse();
    }

    @Test
    void aForgottenDutyEndsByItself() {
        UUID p = data.partner("Forgot")[0];
        partners.setAvailability(p, true, KOLLAM, null);
        idle(p, "9 hours");
        assertThat(alertedAt(KOLLAM, p)).isFalse();
        partners.endIdleDuty();
        assertThat(partners.lastLocation(p).orElseThrow().available()).isFalse();
    }

    @Test
    void onlyPartnersWhoCanCarryTheParcelAreAsked() {
        UUID p = data.partner("Small Bag")[0];
        partners.setAvailability(p, true, KOLLAM, null);
        assertThat(partners.availablePartnersNear(KOLLAM, 5_000, 50_000, 100)).doesNotContain(p);
    }
}
