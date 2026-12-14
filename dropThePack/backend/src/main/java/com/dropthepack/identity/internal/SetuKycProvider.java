package com.dropthepack.identity.internal;

import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * Setu DigiLocker (https://docs.setu.co/data/digilocker/quickstart):
 * create request -> user consents -> status -> fetch Aadhaar -> revoke access.
 * Only the name, date of birth and last four digits are kept; the Aadhaar XML is never stored.
 */
@Component
@ConditionalOnProperty(name = "dtp.integrations.kyc", havingValue = "setu")
class SetuKycProvider implements KycProvider {

    private static final Logger log = LoggerFactory.getLogger(SetuKycProvider.class);
    private static final List<DateTimeFormatter> DOB_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("dd-MM-yyyy"), DateTimeFormatter.ofPattern("dd/MM/yyyy"));

    private final RestClient http;

    SetuKycProvider(RestClient.Builder builder, DtpProperties props) {
        DtpProperties.Setu s = props.setu();
        if (s.clientId() == null || s.clientId().isBlank()) {
            throw new IllegalStateException("SETU_CLIENT_ID is required when DTP_KYC_PROVIDER=setu");
        }
        this.http = builder.baseUrl(s.baseUrl())
                .defaultHeader("x-client-id", s.clientId())
                .defaultHeader("x-client-secret", s.clientSecret())
                .defaultHeader("x-product-instance-id", s.productInstanceId())
                .build();
    }

    @Override
    public Session createSession(String redirectUrl) {
        try {
            JsonNode res = http.post().uri("/api/digilocker/").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("redirectUrl", redirectUrl)).retrieve().body(JsonNode.class);
            if (res == null || res.path("id").isMissingNode()) {
                throw new ApiException(ErrorCode.INTEGRATION_ERROR, "DigiLocker is unavailable. Try again.");
            }
            return new Session(res.path("id").asString(), res.path("url").asString());
        } catch (RestClientException e) {
            log.error("Setu create request failed: {}", e.getMessage());
            throw new ApiException(ErrorCode.INTEGRATION_ERROR, "DigiLocker is unavailable. Try again.");
        }
    }

    @Override
    public VerifiedIdentity fetchIdentity(String sessionId) {
        try {
            JsonNode status = http.get().uri("/api/digilocker/{id}/status", sessionId).retrieve().body(JsonNode.class);
            if (status == null || !"authenticated".equalsIgnoreCase(status.path("status").asString())) {
                throw new ApiException(ErrorCode.KYC_REQUIRED, "DigiLocker consent was not completed");
            }
            JsonNode res = http.get().uri("/api/digilocker/{id}/aadhaar", sessionId).retrieve().body(JsonNode.class);
            JsonNode a = res == null ? null : (res.has("aadhaar") ? res.path("aadhaar") : res);
            if (a == null) {
                throw new ApiException(ErrorCode.KYC_REQUIRED, "Aadhaar could not be read from DigiLocker");
            }
            String name = first(a, "name", "fullName");
            String dob = first(a, "dateOfBirth", "dob");
            String masked = first(a, "maskedNumber", "maskedAadhaarNumber", "aadhaarNumber");
            if (masked != null && masked.length() >= 4) {
                masked = "XXXX-XXXX-" + masked.substring(masked.length() - 4);
            }
            try {
                http.get().uri("/api/digilocker/{id}/revoke", sessionId).retrieve().toBodilessEntity();
            } catch (RestClientException ignored) {
                log.warn("Setu revoke failed for {}", sessionId);
            }
            return new VerifiedIdentity(name, parseDob(dob), masked);
        } catch (RestClientException e) {
            log.error("Setu fetch failed: {}", e.getMessage());
            throw new ApiException(ErrorCode.INTEGRATION_ERROR, "DigiLocker is unavailable. Try again.");
        }
    }

    private static String first(JsonNode n, String... names) {
        for (String name : names) {
            if (n.hasNonNull(name) && !n.path(name).asString().isBlank()) {
                return n.path(name).asString();
            }
        }
        return null;
    }

    private static LocalDate parseDob(String s) {
        if (s == null) {
            return null;
        }
        for (DateTimeFormatter f : DOB_FORMATS) {
            try {
                return LocalDate.parse(s, f);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        return null;
    }
}
