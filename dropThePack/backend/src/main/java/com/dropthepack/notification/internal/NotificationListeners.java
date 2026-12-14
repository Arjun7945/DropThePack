package com.dropthepack.notification.internal;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.identity.KycVerified;
import com.dropthepack.partner.PartnerApproved;
import com.dropthepack.partner.PartnerWentOffDuty;
import com.dropthepack.payment.PaymentEvents;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Turns domain events into the messages people see. Screens: SHIPMENT, LEG, FEED, WALLET, PROFILE. */
@Component
class NotificationListeners {

    private static final int MAX_FANOUT = 100;

    private final Notifier notifier;
    private final DeliveryFacade delivery;

    NotificationListeners(Notifier notifier, DeliveryFacade delivery) {
        this.notifier = notifier;
        this.delivery = delivery;
    }

    // ---------------------------------------------------------------- partners: new work

    @ApplicationModuleListener
    public void on(DeliveryEvents.SegmentOpened e) {
        List<UUID> targets = delivery.partnersToNotify(e.segmentId());
        String title = e.urgent() ? "Urgent: a parcel needs a partner" : "New parcel on your way";
        String money = rupees(e.earningPaise() + e.bonusPaise());
        String body = e.urgent()
                ? "Pick up near " + e.startLabel() + ". Earn " + money + (e.bonusPaise() > 0 ? " including a bonus." : ".")
                : "A parcel starts near " + e.startLabel() + ". Earn up to " + money + ".";
        targets.stream().limit(MAX_FANOUT).forEach(p -> notifier.send(p, e.urgent() ? "LEG_URGENT" : "LEG_OPEN",
                title, body, e.shipmentId(), "FEED", e.urgent(), Map.of("segmentId", e.segmentId().toString())));
    }

    // ---------------------------------------------------------------- matching

    @ApplicationModuleListener
    public void on(DeliveryEvents.SegmentReserved e) {
        notifier.send(e.senderId(), "LEG_ACCEPTED", "A partner joined your delivery",
                "Leg " + e.startLabel() + " → " + e.endLabel() + " has a partner.", e.shipmentId(), "SHIPMENT", false);
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.SegmentReleased e) {
        if ("SENDER_CHANGED_PARTNER".equals(e.reason())) {
            notifier.send(e.partnerId(), "LEG_REMOVED", "Leg reassigned",
                    "The sender chose another partner for this leg. No penalty for you.", e.shipmentId(), "LEG", false);
        } else if ("RETURN".equals(e.reason())) {
            notifier.send(e.partnerId(), "LEG_REMOVED", "Leg no longer needed",
                    "The parcel is going back to the sender. No penalty for you.", e.shipmentId(), "LEG", false);
        } else {
            notifier.send(e.senderId(), "LEG_RELEASED", "Finding a new partner",
                    "A partner dropped out. We are finding someone else for that leg.", e.shipmentId(), "SHIPMENT", false);
        }
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ChainCompleted e) {
        notifier.send(e.senderId(), "CHAIN_COMPLETE", "All partners found",
                "Every leg has a partner. Pay now to start the delivery.", e.shipmentId(), "SHIPMENT", true);
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ShipmentActivated e) {
        e.partnerIds().forEach(p -> notifier.send(p, "LEG_CONFIRMED", "Delivery confirmed",
                "The sender has paid. Your leg is on; check the time and handover point.", e.shipmentId(), "LEG", true));
    }

    // ---------------------------------------------------------------- on the way

    @ApplicationModuleListener
    public void on(DeliveryEvents.PickupCompleted e) {
        notifier.send(e.senderId(), "PICKED_UP", "Parcel picked up", "Your parcel is on its way.", e.shipmentId(),
                "SHIPMENT", false);
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.HandoverCompleted e) {
        if ("PICKUP".equals(e.type())) {
            return;
        }
        notifier.send(e.senderId(), e.withIssue() ? "HANDOVER_ISSUE" : "HANDED_OVER",
                e.withIssue() ? "Handover with a reported issue" : "Parcel handed over",
                e.withIssue() ? "The next partner reported a problem with the parcel's condition. See the photos."
                        : "Your parcel moved to the next partner.", e.shipmentId(), "SHIPMENT", e.withIssue());
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.OutForDelivery e) {
        notifier.send(e.senderId(), "OUT_FOR_DELIVERY", "Out for delivery", "The final partner is heading to the receiver.",
                e.shipmentId(), "SHIPMENT", false);
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ShipmentDelivered e) {
        boolean isReturn = "RETURN".equals(e.type());
        notifier.send(e.senderId(), "DELIVERED", isReturn ? "Parcel returned to you" : "Delivered!",
                isReturn ? "Your parcel is back with you." : "Your parcel was delivered. Rate your partners.",
                e.shipmentId(), "SHIPMENT", false);
        notifier.send(e.finalPartnerId(), "DELIVERY_DONE", "Delivery complete", "Thank you! Your earning is in your wallet.",
                e.shipmentId(), "WALLET", false);
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.DeliveryAttemptFailed e) {
        notifier.send(e.senderId(), "DELIVERY_FAILED", "Receiver not available",
                "The partner could not deliver. Ask them to try again or request a return.", e.shipmentId(), "SHIPMENT", true);
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.PartnerLate e) {
        String body = "Running about " + e.delayMinutes() + " minutes late.";
        notifier.send(e.senderId(), "RUNNING_LATE", "Delivery delayed", body, e.shipmentId(), "SHIPMENT", false);
        notifier.send(e.nextPartnerId(), "RUNNING_LATE", "Handover delayed",
                "The partner before you is " + body.toLowerCase(), e.shipmentId(), "LEG", false);
    }

    // ---------------------------------------------------------------- endings

    @ApplicationModuleListener
    public void on(DeliveryEvents.ShipmentCancelled e) {
        e.releasedPartnerIds().forEach(p -> notifier.send(p, "SHIPMENT_CANCELLED", "Delivery cancelled",
                "The sender cancelled this delivery. Your leg is free.", e.shipmentId(), "LEG", false));
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ShipmentExpired e) {
        notifier.send(e.senderId(), "SHIPMENT_EXPIRED", "Shipment expired",
                "We could not complete it in time. You can create it again with a later deadline.", e.shipmentId(), "SHIPMENT", false);
        e.releasedPartnerIds().forEach(p -> notifier.send(p, "SHIPMENT_EXPIRED", "Delivery did not go ahead",
                "This shipment expired. Your leg is free.", e.shipmentId(), "LEG", false));
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ReturnCreated e) {
        notifier.send(e.senderId(), "RETURN_CREATED", "Return started", "We are finding partners to bring your parcel back.",
                e.returnShipmentId(), "SHIPMENT", false);
        notifier.send(e.custodianId(), "RETURN_CREATED", "Parcel going back",
                "Keep the parcel safe. A partner will collect it from you for the return.", e.originalShipmentId(), "LEG", true);
    }

    // ---------------------------------------------------------------- money and account

    @ApplicationModuleListener
    public void on(PaymentEvents.PaymentCaptured e) {
        notifier.send(e.payerId(), "PAYMENT_RECEIVED", "Payment received", rupees(e.amountPaise()) + " paid.",
                e.shipmentId(), "SHIPMENT", false);
    }

    @ApplicationModuleListener
    public void on(PaymentEvents.RefundIssued e) {
        notifier.send(e.payerId(), "REFUND", "Refund on its way",
                rupees(e.amountPaise()) + " will reach your account in 5–7 working days.", e.shipmentId(), "SHIPMENT", false);
    }

    @ApplicationModuleListener
    public void on(PaymentEvents.EarningCredited e) {
        notifier.send(e.partnerId(), "EARNING", "You earned " + rupees(e.amountPaise()), "Added to your wallet.",
                e.shipmentId(), "WALLET", false);
    }

    @ApplicationModuleListener
    public void on(PaymentEvents.PayoutStatusChanged e) {
        String body = switch (e.status()) {
            case "PAID" -> rupees(e.amountPaise()) + " was sent to your account.";
            case "FAILED" -> "Your payout of " + rupees(e.amountPaise()) + " failed and is back in your wallet.";
            default -> "Your payout of " + rupees(e.amountPaise()) + " is being processed.";
        };
        notifier.send(e.partnerId(), "PAYOUT_" + e.status(), "Payout update", body, null, "WALLET", false);
    }

    @ApplicationModuleListener
    public void on(KycVerified e) {
        notifier.send(e.userId(), "KYC_VERIFIED", "Identity verified", "You can now send parcels and apply as a partner.",
                null, "PROFILE", false);
    }

    @ApplicationModuleListener
    public void on(PartnerApproved e) {
        notifier.send(e.partnerId(), "PARTNER_APPROVED", "You are a delivery partner",
                "Add a vehicle and your journeys to start earning.", null, "PROFILE", false);
    }

    @ApplicationModuleListener
    public void on(PartnerWentOffDuty e) {
        notifier.send(e.partnerId(), "OFF_DUTY", "You're off duty now",
                "We hadn't heard from you for a while. Switch to Available to get nearby parcels again.", null, "DUTY", false);
    }

    private static String rupees(long paise) {
        return paise % 100 == 0 ? "₹" + paise / 100 : String.format("₹%.2f", paise / 100.0);
    }
}
