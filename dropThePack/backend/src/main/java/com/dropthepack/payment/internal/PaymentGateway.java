package com.dropthepack.payment.internal;

import java.util.Map;

/** The payment provider: checkout orders, signature checks, refunds and payouts. */
interface PaymentGateway {

    String name();

    /** Public key the app passes to the checkout SDK (null for the fake gateway). */
    String publicKey();

    String createOrder(long amountPaise, String receipt, Map<String, String> notes);

    boolean verifyCheckoutSignature(String orderId, String paymentId, String signature);

    boolean verifyWebhookSignature(String body, String signature);

    /** Returns the provider's refund id. */
    String refund(String paymentId, long amountPaise);

    /** Registers the partner's UPI id or bank account with the payout provider; returns its account id. */
    String linkPayoutAccount(String partnerName, String partnerPhone, String method, String account, String ifsc);

    /** Starts a payout; returns the provider reference. {@code instant} payouts complete without a webhook. */
    PayoutStart payout(String providerAccountId, String method, long amountPaise, String reference);

    record PayoutStart(String reference, boolean paidAlready) {}
}
