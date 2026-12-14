package com.dropthepack.payment;

import java.util.UUID;

/** Events other modules may react to (mainly notifications). */
public final class PaymentEvents {

    private PaymentEvents() {}

    public record PaymentCaptured(UUID paymentId, UUID shipmentId, UUID payerId, String kind, long amountPaise) {}

    public record RefundIssued(UUID paymentId, UUID shipmentId, UUID payerId, long amountPaise) {}

    public record EarningCredited(UUID partnerId, UUID shipmentId, long amountPaise) {}

    public record PayoutStatusChanged(UUID payoutId, UUID partnerId, long amountPaise, String status) {}
}
