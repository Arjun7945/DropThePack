package com.dropthepack.payment.internal;

import com.dropthepack.shared.crypto.SecureCodes;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Offline gateway for development and demos. The app shows a "simulate payment" button and sends the
 * signature {@value #FAKE_SIGNATURE}; refunds and payouts succeed at once.
 */
@Component
@ConditionalOnProperty(name = "dtp.integrations.payment", havingValue = "fake", matchIfMissing = true)
class FakePaymentGateway implements PaymentGateway {

    static final String FAKE_SIGNATURE = "fake-signature";
    private static final Logger log = LoggerFactory.getLogger(FakePaymentGateway.class);

    @Override
    public String name() {
        return "FAKE";
    }

    @Override
    public String publicKey() {
        return null;
    }

    @Override
    public String createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        return "order_fake_" + SecureCodes.token(9);
    }

    @Override
    public boolean verifyCheckoutSignature(String orderId, String paymentId, String signature) {
        return FAKE_SIGNATURE.equals(signature) && paymentId != null && paymentId.startsWith("pay_fake_");
    }

    @Override
    public boolean verifyWebhookSignature(String body, String signature) {
        return false;
    }

    @Override
    public String refund(String paymentId, long amountPaise) {
        log.info("[fake-gateway] refund {} paise on {}", amountPaise, paymentId);
        return "rfnd_fake_" + SecureCodes.token(9);
    }

    @Override
    public String linkPayoutAccount(String partnerName, String partnerPhone, String method, String account, String ifsc) {
        return "fa_fake_" + SecureCodes.token(9);
    }

    @Override
    public PayoutStart payout(String providerAccountId, String method, long amountPaise, String reference) {
        log.info("[fake-gateway] payout {} paise to {}", amountPaise, providerAccountId);
        return new PayoutStart("pout_fake_" + SecureCodes.token(9), true);
    }
}
