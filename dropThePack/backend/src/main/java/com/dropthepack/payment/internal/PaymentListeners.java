package com.dropthepack.payment.internal;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.payment.PaymentEvents;
import com.dropthepack.payment.internal.Ledger.Account;
import com.dropthepack.payment.internal.Ledger.Line;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Money movements driven by delivery events. Each listener runs after the delivery change committed,
 * in its own transaction, and is retried from the event outbox if it fails.
 */
@Component
class PaymentListeners {

    private static final Logger log = LoggerFactory.getLogger(PaymentListeners.class);
    private static final Set<String> FINISHED = Set.of("DELIVERED", "RETURNED", "CANCELLED", "EXPIRED");
    private static final Set<String> PAID_LEG = Set.of("COMPLETED", "REPLACED");

    private final Ledger ledger;
    private final PaymentService payments;
    private final WalletService wallets;
    private final DeliveryFacade delivery;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    PaymentListeners(Ledger ledger, PaymentService payments, WalletService wallets, DeliveryFacade delivery,
                     ApplicationEventPublisher events, JdbcTemplate jdbc, TransactionTemplate tx) {
        this.ledger = ledger;
        this.payments = payments;
        this.wallets = wallets;
        this.delivery = delivery;
        this.events = events;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /** A partner finished a leg: pay their share from escrow, and any replacement bonus from the platform. */
    @ApplicationModuleListener
    public void on(DeliveryEvents.SegmentCompleted e) {
        credit(e.shipmentId(), e.segmentId(), e.partnerId(), e.earningPaise(), e.bonusPaise());
    }

    private void credit(UUID shipmentId, UUID segmentId, UUID partnerId, long earning, long bonus) {
        ledger.lockWallet(partnerId);
        if (earning > 0 && !ledger.segmentCredited(segmentId, "LEG_EARNING")) {
            ledger.post("LEG_EARNING", shipmentId, segmentId, null, List.of(
                    new Line(Account.ESCROW, null, -earning),
                    new Line(Account.PARTNER_WALLET, partnerId, earning)));
            events.publishEvent(new PaymentEvents.EarningCredited(partnerId, shipmentId, earning));
        }
        if (bonus > 0 && !ledger.segmentCredited(segmentId, "LEG_BONUS")) {
            ledger.post("LEG_BONUS", shipmentId, segmentId, "Replacement bonus", List.of(
                    new Line(Account.PLATFORM_REVENUE, null, -bonus),
                    new Line(Account.PARTNER_WALLET, partnerId, bonus)));
        }
    }

    /** A paid shipment was cancelled before pickup: refund all but the cancellation fee. */
    @ApplicationModuleListener
    public void on(DeliveryEvents.ShipmentCancelled e) {
        if (!e.paid()) {
            return;
        }
        Payment p = payments.captured(e.shipmentId(), "DELIVERY");
        if (p == null) {
            return;
        }
        long fee = Math.min(e.feePaise(), p.refundable());
        if (fee > 0 && !feeTaken(e.shipmentId())) {
            ledger.post("CANCELLATION_FEE", e.shipmentId(), null, null, List.of(
                    new Line(Account.ESCROW, null, -fee),
                    new Line(Account.PLATFORM_REVENUE, null, fee)));
        }
        payments.refundNow(p.getId(), p.refundable() - fee, false);
    }

    private boolean feeTaken(UUID shipmentId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE shipment_id = ? AND entry_type = 'CANCELLATION_FEE'",
                Integer.class, shipmentId);
        return n != null && n > 0;
    }

    /** The return fee was paid against the original shipment; move it to the return's own escrow. */
    @ApplicationModuleListener
    public void on(DeliveryEvents.ReturnCreated e) {
        Integer done = jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE shipment_id = ? AND entry_type = 'RETURN_FUNDING'",
                Integer.class, e.returnShipmentId());
        if (done != null && done > 0) {
            return;
        }
        long amount = delivery.money(e.returnShipmentId()).totalPaise();
        ledger.post("RETURN_FUNDING", null, null, "Return fee moved to the return shipment", List.of(
                new Line(Account.ESCROW, null, -amount, e.originalShipmentId()),
                new Line(Account.ESCROW, null, amount, e.returnShipmentId())));
    }

    @ApplicationModuleListener
    public void on(PaymentService.RefundDue e) {
        payments.refundNow(e.paymentId(), e.amountPaise(), e.duplicate());
    }

    @ApplicationModuleListener
    public void on(WalletService.PayoutRequested e) {
        wallets.sendPayout(e.payoutId());
    }

    /**
     * Closes the books on finished shipments: once every leg that was carried has been paid, whatever is
     * left in escrow (the platform fee, rounding) becomes platform revenue.
     */
    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT2M")
    @SchedulerLock(name = "payment.settle", lockAtMostFor = "PT9M")
    void settleEscrow() {
        List<UUID> open = jdbc.queryForList("""
                SELECT shipment_id FROM ledger_entry
                WHERE account_type = 'ESCROW' AND shipment_id IS NOT NULL
                GROUP BY shipment_id HAVING SUM(amount_paise) <> 0
                ORDER BY max(created_at) LIMIT 200
                """, UUID.class);
        for (UUID id : open) {
            try {
                tx.executeWithoutResult(s -> settle(id));
            } catch (RuntimeException ex) {
                log.warn("Could not settle escrow of {}: {}", id, ex.getMessage());
            }
        }
    }

    void settle(UUID shipmentId) {
        DeliveryFacade.ShipmentFacts facts = delivery.facts(shipmentId);
        if (!FINISHED.contains(facts.status())) {
            return;
        }
        for (DeliveryFacade.LegFact leg : facts.legs()) {
            if (PAID_LEG.contains(leg.status())) {
                credit(shipmentId, leg.segmentId(), leg.partnerId(), leg.earningPaise(), leg.bonusPaise());
            }
        }
        long left = ledger.escrowOf(shipmentId);
        if (left > 0) {
            ledger.post("ESCROW_SETTLEMENT", shipmentId, null, "Platform fee and rounding", List.of(
                    new Line(Account.ESCROW, null, -left),
                    new Line(Account.PLATFORM_REVENUE, null, left)));
        } else if (left < 0) {
            log.error("Escrow of shipment {} is negative ({} paise); check the ledger", shipmentId, left);
        }
    }

}
