package com.dropthepack.messaging.internal;

import com.dropthepack.messaging.SmsGateway;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * MSG91 Flow API. Each template must be approved on the DLT portal and mapped to a MSG91 flow.
 * Template variables used: login and delivery OTP templates use {@code ##otp##} (delivery also
 * {@code ##code##}); the tracking template uses {@code ##sender##} and {@code ##link##}.
 */
@Component
@ConditionalOnProperty(name = "dtp.integrations.sms", havingValue = "msg91")
class Msg91SmsGateway implements SmsGateway {

    private static final Logger log = LoggerFactory.getLogger(Msg91SmsGateway.class);

    private final RestClient http;
    private final DtpProperties.Msg91 cfg;

    Msg91SmsGateway(RestClient.Builder builder, DtpProperties props) {
        this.cfg = props.msg91();
        if (cfg.authKey() == null || cfg.authKey().isBlank()) {
            throw new IllegalStateException("MSG91_AUTH_KEY is required when DTP_SMS_PROVIDER=msg91");
        }
        this.http = builder.baseUrl(cfg.baseUrl()).defaultHeader("authkey", cfg.authKey()).build();
    }

    @Override
    public void sendLoginOtp(String phone, String otp) {
        flow(cfg.loginOtpTemplateId(), phone, Map.of("otp", otp));
    }

    @Override
    public void sendDeliveryOtp(String phone, String otp, String shipmentCode) {
        flow(cfg.deliveryOtpTemplateId(), phone, Map.of("otp", otp, "code", shipmentCode));
    }

    @Override
    public void sendTrackingLink(String phone, String receiverName, String senderName, String url) {
        flow(cfg.trackingLinkTemplateId(), phone, Map.of("sender", senderName, "link", url));
    }

    private void flow(String templateId, String phone, Map<String, String> vars) {
        java.util.HashMap<String, String> recipient = new java.util.HashMap<>(vars);
        recipient.put("mobiles", phone.replace("+", ""));
        Map<String, Object> body = Map.of("template_id", templateId, "short_url", "0", "recipients", List.of(recipient));
        try {
            http.post().uri("/api/v5/flow").contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            log.error("MSG91 send failed: {}", e.getMessage());
            throw new ApiException(ErrorCode.INTEGRATION_ERROR, "Could not send SMS right now. Try again.");
        }
    }
}
