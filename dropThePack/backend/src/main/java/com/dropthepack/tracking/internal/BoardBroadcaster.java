package com.dropthepack.tracking.internal;

import com.dropthepack.delivery.DeliveryEvents;
import java.util.Map;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Keeps every partner's open board live: when a package needs a partner or a leg gets taken, a small message
 * goes to {@code /topic/board} and the web app refreshes its list. The message carries no personal data.
 */
@Component
class BoardBroadcaster {

    static final String TOPIC = "/topic/board";

    private final SimpMessagingTemplate broker;

    BoardBroadcaster(SimpMessagingTemplate broker) {
        this.broker = broker;
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.SegmentOpened e) {
        broker.convertAndSend(TOPIC, (Object) Map.of("type", "LEG_OPENED", "segmentId", e.segmentId().toString(),
                "shipmentId", e.shipmentId().toString(), "urgent", e.urgent(),
                "startLabel", e.startLabel() == null ? "" : e.startLabel(),
                "earningPaise", e.earningPaise() + e.bonusPaise()));
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.SegmentReserved e) {
        broker.convertAndSend(TOPIC, (Object) Map.of("type", "LEG_TAKEN", "segmentId", e.segmentId().toString(),
                "shipmentId", e.shipmentId().toString()));
    }
}
