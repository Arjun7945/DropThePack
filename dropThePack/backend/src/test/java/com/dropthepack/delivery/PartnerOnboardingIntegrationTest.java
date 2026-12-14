package com.dropthepack.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dropthepack.AbstractIntegrationTest;
import com.dropthepack.TestData;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The order a new partner goes through: identity, capacity, vehicle; and the response shapes the web app relies on. */
class PartnerOnboardingIntegrationTest extends AbstractIntegrationTest {

    private static final String CAPACITY = """
            {"defaultMode":"MOTORBIKE","maxWeightG":10000,"maxLengthMm":600,"maxWidthMm":400,"maxHeightMm":400,"maxParcels":3}""";

    @Autowired WebApplicationContext context;
    @Autowired TestData data;
    @Autowired JdbcTemplate jdbc;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private static MockHttpServletRequestBuilder as(UUID user, MockHttpServletRequestBuilder req) {
        return req.with(jwt().jwt(j -> j.subject(user.toString()))).contentType(MediaType.APPLICATION_JSON);
    }

    private static String vehicle(String type, String reg) {
        return "{\"type\":\"%s\",\"name\":\"Honda\",\"regNumber\":\"%s\",\"color\":\"red\"}".formatted(type, reg);
    }

    @Test
    void identityComesBeforeThePartnerProfile() throws Exception {
        UUID user = data.verifiedUser("Not Verified Yet");
        jdbc.update("UPDATE app_user SET kyc_status = 'NONE' WHERE id = ?", user);
        mvc.perform(as(user, post("/api/v1/partner/apply")).content(CAPACITY))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("KYC_REQUIRED"));
    }

    /** The web app replaces its cached partner with these answers; without "vehicles" every Deliver screen crashed. */
    @Test
    void applyAndCapacityAnswerWithTheWholePartnerIncludingVehicles() throws Exception {
        UUID user = data.verifiedUser("Whole Partner");
        mvc.perform(as(user, post("/api/v1/partner/apply")).content(CAPACITY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.kycStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.vehicles").isArray());
        mvc.perform(as(user, post("/api/v1/partner/vehicles")).content(vehicle("CAR", "KL 55 AA 1001"))).andExpect(status().isOk());
        mvc.perform(as(user, put("/api/v1/partner/capacity")).content(CAPACITY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicles[0].regNumber").value("KL55AA1001"));
    }

    @Test
    void aPlateInUseIsExplainedAndMotorVehiclesNeedOne() throws Exception {
        UUID first = data.partner("Plate Owner")[0];
        UUID second = data.partner("Plate Copier")[0];
        mvc.perform(as(first, post("/api/v1/partner/vehicles")).content(vehicle("CAR", "KL-10-AH-9001"))).andExpect(status().isOk());
        String message = mvc.perform(as(second, post("/api/v1/partner/vehicles")).content(vehicle("CAR", "kl10ah9001")))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
        assertThat(message).contains("KL10AH9001 is already registered by another partner");
        mvc.perform(as(second, post("/api/v1/partner/vehicles")).content(vehicle("SCOOTER", "")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(as(second, post("/api/v1/partner/vehicles")).content(vehicle("BICYCLE", ""))).andExpect(status().isOk());
    }

    @Test
    void strangersCannotSeeWhereAShipmentsPartnersAre() throws Exception {
        UUID user = data.verifiedUser("Curious");
        mvc.perform(as(user, get("/api/v1/tracking/shipments/{id}/positions", UUID.randomUUID()))).andExpect(status().isNotFound());
    }
}
