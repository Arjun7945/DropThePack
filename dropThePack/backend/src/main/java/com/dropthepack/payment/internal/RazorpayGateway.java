package com.dropthepack.payment.internal;

import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.Hasher;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * Razorpay Orders + Standard Checkout for payments, Refunds API, and RazorpayX (contacts, fund accounts,
 * payouts) for partner earnings. Signatures are HMAC-SHA256 hex as documented by Razorpay.
 */
@Component
@ConditionalOnProperty(name = "dtp.integrations.payment", havingValue = "razorpay")
class RazorpayGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(RazorpayGateway.class);

    private final RestClient http;
    private final DtpProperties.Razorpay cfg;

    RazorpayGateway(RestClient.Builder builder, DtpProperties props) {
        this.cfg = props.razorpay();
        if (blank(cfg.keyId()) || blank(cfg.keySecret()) || blank(cfg.webhookSecret())) {
            throw new IllegalStateException(
                    "RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET are required when DTP_PAYMENT_PROVIDER=razorpay");
        }
        String basic = Base64.getEncoder().encodeToString((cfg.keyId() + ":" + cfg.keySecret()).getBytes(StandardCharsets.UTF_8));
        this.http = builder.baseUrl(cfg.baseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Basic " + basic)
                .build();
    }

    @Override
    public String name() {
        return "RAZORPAY";
    }

    @Override
    public String publicKey() {
        return cfg.keyId();
    }

    @Override
    public String createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        Map<String, Object> body = Map.of("amount", amountPaise, "currency", "INR", "receipt", receipt, "notes", notes);
        return id(call("/v1/orders", body, null), "order");
    }

    @Override
    public boolean verifyCheckoutSignature(String orderId, String paymentId, String signature) {
        if (orderId == null || paymentId == null || signature == null) {
            return false;
        }
        return Hasher.constantTimeEquals(Hasher.hmacSha256Hex(cfg.keySecret(), orderId + "|" + paymentId), signature);
    }

    @Override
    public boolean verifyWebhookSignature(String body, String signature) {
        if (body == null || signature == null) {
            return false;
        }
        return Hasher.constantTimeEquals(Hasher.hmacSha256Hex(cfg.webhookSecret(), body), signature);
    }

    @Override
    public String refund(String paymentId, long amountPaise) {
        return id(call("/v1/payments/" + paymentId + "/refund", Map.of("amount", amountPaise, "speed", "normal"), null), "refund");
    }

    @Override
    public String linkPayoutAccount(String partnerName, String partnerPhone, String method, String account, String ifsc) {
        String contactId = id(call("/v1/contacts", Map.of("name", partnerName, "contact", partnerPhone.replace("+", ""),
                "type", "vendor", "reference_id", "dtp-" + partnerPhone.hashCode()), null), "contact");
        Map<String, Object> body = new HashMap<>();
        body.put("contact_id", contactId);
        if ("UPI".equals(method)) {
            body.put("account_type", "vpa");
            body.put("vpa", Map.of("address", account));
        } else {
            body.put("account_type", "bank_account");
            body.put("bank_account", Map.of("name", partnerName, "ifsc", ifsc, "account_number", account));
        }
        return id(call("/v1/fund_accounts", body, null), "fund account");
    }

    @Override
    public PayoutStart payout(String providerAccountId, String method, long amountPaise, String reference) {
        if (blank(cfg.payoutAccountNumber())) {
            throw new ApiException(ErrorCode.INTEGRATION_ERROR, "Payouts are not configured (RAZORPAYX_ACCOUNT_NUMBER)");
        }
        Map<String, Object> body = new HashMap<>();
        body.put("account_number", cfg.payoutAccountNumber());
        body.put("fund_account_id", providerAccountId);
        body.put("amount", amountPaise);
        body.put("currency", "INR");
        body.put("mode", "UPI".equals(method) ? "UPI" : "IMPS");
        body.put("purpose", "payout");
        body.put("queue_if_low_balance", true);
        body.put("reference_id", reference);
        body.put("narration", "Drop the Pack earnings");
        return new PayoutStart(id(call("/v1/payouts", body, reference), "payout"), false);
    }

    private JsonNode call(String path, Object body, String idempotencyKey) {
        try {
            RestClient.RequestBodySpec req = http.post().uri(path).contentType(MediaType.APPLICATION_JSON);
            if (idempotencyKey != null) {
                req = req.header("X-Payout-Idempotency", idempotencyKey);
            }
            return req.body(body).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            log.error("Razorpay call {} failed: {}", path, e.getMessage());
            throw new ApiException(ErrorCode.INTEGRATION_ERROR, "The payment provider is not responding. Try again.");
        }
    }

    private static String id(JsonNode node, String what) {
        String id = node == null ? null : node.path("id").asString(null);
        if (id == null || id.isBlank()) {
            throw new ApiException(ErrorCode.INTEGRATION_ERROR, "The payment provider did not return a " + what + " id");
        }
        return id;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
