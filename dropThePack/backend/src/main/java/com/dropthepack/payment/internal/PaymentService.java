package com.dropthepack.payment.internal;

import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.payment.PaymentEvents;
import com.dropthepack.payment.internal.Ledger.Account;
import com.dropthepack.payment.internal.Ledger.Line;
import com.dropthepack.shared.persistence.RowLocks;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Checkout and capture. A capture is recorded once, whichever arrives first: the app's signed
 * confirmation or Razorpay's webhook. Captured money goes to the shipment's escrow and the delivery
 * core is told; if the shipment can no longer use it (expired meanwhile), it is refunded in full.
 */
@Service
class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final PayoutRepository payouts;
    private final Ledger ledger;
    private final PaymentGateway gateway;
    private final DeliveryFacade delivery;
    private final IdentityFacade identity;
    private final ApplicationEventPublisher events;
    private final ObjectMapper mapper;
    private final RowLocks rowLocks;

    PaymentService(PaymentRepository payments, PayoutRepository payouts, Ledger ledger, PaymentGateway gateway,
                   DeliveryFacade delivery, IdentityFacade identity, ApplicationEventPublisher events, ObjectMapper mapper,
                   RowLocks rowLocks) {
        this.payments = payments;
        this.payouts = payouts;
        this.ledger = ledger;
        this.gateway = gateway;
        this.delivery = delivery;
        this.identity = identity;
        this.events = events;
        this.mapper = mapper;
        this.rowLocks = rowLocks;
    }

    record Checkout(UUID paymentId, String provider, String keyId, String orderId, long amountPaise, String currency,
                    String description, String payerName, String payerPhone) {}

    record PaymentView(UUID id, UUID shipmentId, String kind, long amountPaise, long refundedPaise, String status,
                       String provider, String providerOrderId, String providerPaymentId, String failureReason,
                       java.time.Instant createdAt) {}

    /** Refund to run after commit (see {@link PaymentListeners}). */
    record RefundDue(UUID paymentId, long amountPaise, String reason, boolean duplicate) {}

    @Transactional
    public Checkout checkout(UUID payerId, UUID shipmentId, String kind) {
        DeliveryFacade.PaymentQuote quote = delivery.paymentQuote(shipmentId, payerId, kind);
        if (quote.amountPaise() <= 0) {
            throw ApiException.invalidState("Nothing to pay");
        }
        List<Payment> existing = payments.findByShipmentIdOrderByCreatedAtDesc(shipmentId);
        if (existing.stream().anyMatch(p -> p.getKind().equals(kind) && p.isCaptured())) {
            throw ApiException.invalidState("This has already been paid");
        }
        Payment payment = existing.stream()
                .filter(p -> p.getKind().equals(kind) && p.getStatus() == Payment.Status.CREATED
                        && p.getAmountPaise() == quote.amountPaise() && p.getProvider().equals(gateway.name()))
                .findFirst()
                .orElseGet(() -> {
                    String receipt = kind.substring(0, 3) + "-" + shipmentId.toString().substring(0, 8);
                    String orderId = gateway.createOrder(quote.amountPaise(), receipt,
                            Map.of("shipmentId", shipmentId.toString(), "kind", kind));
                    return payments.save(new Payment(shipmentId, payerId, kind, quote.amountPaise(), gateway.name(), orderId));
                });
        var payer = identity.find(payerId);
        return new Checkout(payment.getId(), gateway.name(), gateway.publicKey(), payment.getProviderOrderId(),
                payment.getAmountPaise(), payment.getCurrency(), quote.description(),
                payer.map(u -> u.fullName()).orElse(null), identity.phone(payerId));
    }

    /** The app reports a successful checkout with Razorpay's signature. */
    @Transactional
    public PaymentView verify(UUID payerId, UUID paymentId, String providerPaymentId, String signature) {
        Payment p = rowLocks.lock(Payment.class, paymentId)
                .filter(x -> x.getPayerId().equals(payerId))
                .orElseThrow(() -> ApiException.notFound("Payment"));
        if (p.isCaptured()) {
            return view(p);
        }
        if (!gateway.verifyCheckoutSignature(p.getProviderOrderId(), providerPaymentId, signature)) {
            throw new ApiException(ErrorCode.PAYMENT_FAILED, "We could not confirm this payment");
        }
        capture(p, providerPaymentId);
        return view(p);
    }

    /** Razorpay webhook: the source of truth when the app was closed before confirming. */
    @Transactional
    public void webhook(String body, String signature) {
        if (!gateway.verifyWebhookSignature(body, signature)) {
            throw ApiException.forbidden("Invalid webhook signature");
        }
        JsonNode root = mapper.readTree(body);
        String event = root.path("event").asString("");
        JsonNode payload = root.path("payload");
        switch (event) {
            case "payment.captured", "order.paid" -> {
                JsonNode pay = payload.path("payment").path("entity");
                String orderId = pay.path("order_id").asString(null);
                String paymentId = pay.path("id").asString(null);
                if (orderId != null && paymentId != null) {
                    payments.lockByOrderId(orderId).ifPresent(p -> {
                        if (!p.isCaptured()) {
                            capture(p, paymentId);
                        }
                    });
                }
            }
            case "payment.failed" -> {
                JsonNode pay = payload.path("payment").path("entity");
                payments.lockByOrderId(pay.path("order_id").asString("")).ifPresent(p -> {
                    if (p.getStatus() == Payment.Status.CREATED) {
                        p.failed(pay.path("error_description").asString("Payment failed"));
                    }
                });
            }
            case "payout.processed" -> payoutUpdate(payload, true);
            case "payout.failed", "payout.reversed", "payout.rejected" -> payoutUpdate(payload, false);
            default -> log.debug("Ignoring Razorpay webhook {}", event);
        }
    }

    private void payoutUpdate(JsonNode payload, boolean paid) {
        String ref = payload.path("payout").path("entity").path("id").asString(null);
        if (ref == null) {
            return;
        }
        payouts.findByProviderRef(ref).flatMap(p -> rowLocks.lock(Payout.class, p.getId())).ifPresent(p -> {
            if (p.getStatus() != Payout.Status.PROCESSING && p.getStatus() != Payout.Status.REQUESTED) {
                return;
            }
            if (paid) {
                p.paid(java.time.Instant.now());
            } else {
                p.failed();
                ledger.post("PAYOUT_REVERSAL", null, null, "Payout " + p.getId() + " failed", List.of(
                        new Line(Account.PAYOUT_CLEARING, p.getPartnerId(), -p.getAmountPaise()),
                        new Line(Account.PARTNER_WALLET, p.getPartnerId(), p.getAmountPaise())));
            }
            events.publishEvent(new PaymentEvents.PayoutStatusChanged(p.getId(), p.getPartnerId(), p.getAmountPaise(),
                    p.getStatus().name()));
        });
    }

    private void capture(Payment p, String providerPaymentId) {
        boolean duplicate = payments.findByShipmentIdOrderByCreatedAtDesc(p.getShipmentId()).stream()
                .anyMatch(o -> !o.getId().equals(p.getId()) && o.getKind().equals(p.getKind()) && o.isCaptured());
        if (duplicate) {
            // The sender paid twice through two checkouts: give the second payment back.
            p.duplicate(providerPaymentId);
            events.publishEvent(new RefundDue(p.getId(), p.getAmountPaise(), "Duplicate payment", true));
            payments.flush();
            return;
        }
        p.captured(providerPaymentId);
        payments.flush();
        ledger.post("PAYMENT_CAPTURED", p.getShipmentId(), null, p.getKind(), List.of(
                new Line(Account.SENDER_PAYMENT, p.getPayerId(), -p.getAmountPaise()),
                new Line(Account.ESCROW, null, p.getAmountPaise())));
        events.publishEvent(new PaymentEvents.PaymentCaptured(p.getId(), p.getShipmentId(), p.getPayerId(), p.getKind(),
                p.getAmountPaise()));
        boolean used = delivery.onPaymentCaptured(p.getShipmentId(), p.getKind(), p.getAmountPaise());
        if (!used) {
            events.publishEvent(new RefundDue(p.getId(), p.getAmountPaise(), "Shipment no longer available", false));
        }
    }

    /** Runs a refund at the provider and records it. Called after commit, so it is never undone by a rollback. */
    @Transactional
    public void refundNow(UUID paymentId, long requested, boolean duplicate) {
        Payment p = rowLocks.lock(Payment.class, paymentId).orElseThrow();
        if (duplicate) {
            if (p.isDuplicatePendingRefund()) {
                gateway.refund(p.getProviderPaymentId(), p.getAmountPaise());
                p.duplicateRefunded();
            }
            return;
        }
        long amount = Math.min(requested, p.refundable());
        if (amount <= 0) {
            return;
        }
        gateway.refund(p.getProviderPaymentId(), amount);
        p.refunded(amount);
        ledger.post("REFUND", p.getShipmentId(), null, null, List.of(
                new Line(Account.ESCROW, null, -amount),
                new Line(Account.SENDER_PAYMENT, p.getPayerId(), amount)));
        events.publishEvent(new PaymentEvents.RefundIssued(p.getId(), p.getShipmentId(), p.getPayerId(), amount));
    }

    @Transactional(readOnly = true)
    public List<PaymentView> forShipment(UUID userId, UUID shipmentId, boolean staff) {
        if (!staff && delivery.relation(shipmentId, userId) != DeliveryFacade.Relation.SENDER) {
            throw ApiException.notFound("Shipment");
        }
        return payments.findByShipmentIdOrderByCreatedAtDesc(shipmentId).stream().map(PaymentService::view).toList();
    }

    Payment captured(UUID shipmentId, String kind) {
        return payments.findByShipmentIdOrderByCreatedAtDesc(shipmentId).stream()
                .filter(p -> p.getKind().equals(kind) && p.isCaptured()).findFirst().orElse(null);
    }

    static PaymentView view(Payment p) {
        return new PaymentView(p.getId(), p.getShipmentId(), p.getKind(), p.getAmountPaise(), p.getRefundedPaise(),
                p.getStatus().name(), p.getProvider(), p.getProviderOrderId(), p.getProviderPaymentId(),
                p.getFailureReason(), p.getCreatedAt());
    }
}
