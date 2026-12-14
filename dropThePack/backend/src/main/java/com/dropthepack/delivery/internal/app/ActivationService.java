package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.internal.domain.Handover;
import com.dropthepack.delivery.internal.domain.HandoverRepository;
import com.dropthepack.delivery.internal.domain.HandoverType;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.messaging.SmsGateway;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.Hasher;
import com.dropthepack.shared.crypto.SecureCodes;
import com.dropthepack.shared.tx.AfterCommit;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Payment received (or a prepaid return fully matched): confirm every leg, create the handovers with
 * their codes, fix the timetable, and send the receiver a tracking link.
 */
@Service
public class ActivationService {

    public static final String TRACKING_PURPOSE = "tracking";

    private final SegmentRepository segments;
    private final HandoverRepository handovers;
    private final ScheduleService schedule;
    private final HandoverCodes codes;
    private final IdentityFacade identity;
    private final SmsGateway sms;
    private final FieldCipher cipher;
    private final Hasher hasher;
    private final Timeline timeline;
    private final ApplicationEventPublisher events;
    private final DtpProperties props;
    private final Clock clock;

    ActivationService(SegmentRepository segments, HandoverRepository handovers, ScheduleService schedule,
                      HandoverCodes codes, IdentityFacade identity, SmsGateway sms, FieldCipher cipher, Hasher hasher,
                      Timeline timeline, ApplicationEventPublisher events, DtpProperties props, Clock clock) {
        this.segments = segments;
        this.handovers = handovers;
        this.schedule = schedule;
        this.codes = codes;
        this.identity = identity;
        this.sms = sms;
        this.cipher = cipher;
        this.hasher = hasher;
        this.timeline = timeline;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    /** Caller holds the shipment lock. */
    public void activate(Shipment shipment) {
        shipment.activate(clock.instant());
        List<Segment> chain = segments.findByShipmentAndStatuses(shipment.getId(), SegmentStatus.LIVE);
        List<UUID> partnerIds = new ArrayList<>();
        for (Segment s : chain) {
            if (s.getStatus() == SegmentStatus.RESERVED) {
                s.confirm();
            }
            partnerIds.add(s.getPartnerId());
        }
        segments.flush();

        UUID giver = shipment.isReturn() ? shipment.getInitialCustodianId() : shipment.getSenderId();
        List<Handover> created = new ArrayList<>();
        created.add(new Handover(shipment.getId(), HandoverType.PICKUP, 0, null, chain.getFirst().getId(), giver,
                shipment.getPickupPoint(), null));
        for (int i = 0; i + 1 < chain.size(); i++) {
            Segment from = chain.get(i);
            created.add(new Handover(shipment.getId(), HandoverType.RELAY, from.getSeq(), from.getId(),
                    chain.get(i + 1).getId(), null, from.getEndPoint(), null));
        }
        Segment last = chain.getLast();
        created.add(new Handover(shipment.getId(), HandoverType.FINAL, last.getSeq(), last.getId(), null, null,
                shipment.getDropPoint(), null));
        handovers.saveAllAndFlush(created);
        schedule.recompute(shipment);
        for (Handover h : created) {
            if (h.getType() != HandoverType.FINAL) {
                codes.issue(h);
            }
        }

        String token = SecureCodes.token(24);
        shipment.setTrackingTokenHash(hasher.hmac(TRACKING_PURPOSE, token));
        String receiverPhone = cipher.decrypt(shipment.getReceiverPhoneEnc());
        String receiverName = cipher.decrypt(shipment.getReceiverNameEnc());
        String senderName = identity.find(shipment.getSenderId()).map(u -> u.fullName()).orElse("Someone");
        String url = props.webAppUrl() + "/t/" + token;
        AfterCommit.run(() -> sms.sendTrackingLink(receiverPhone, receiverName, senderName, url));

        timeline.add(shipment.getId(), "ACTIVATED", null,
                shipment.isReturn() ? "Return confirmed. The parcel is on its way back." : "Payment received. Delivery is on.");
        events.publishEvent(new DeliveryEvents.ShipmentActivated(shipment.getId(), shipment.getSenderId(), partnerIds));
        events.publishEvent(new DeliveryEvents.ShipmentStatusChanged(shipment.getId(), shipment.getStatus().name()));
    }
}
