package com.dropthepack.tracking.internal;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/** Pushes live updates to everyone watching a shipment. Messages carry a {@code type} the app switches on. */
@Component
class LiveBroadcaster {

    private final SimpMessagingTemplate broker;

    LiveBroadcaster(SimpMessagingTemplate broker) {
        this.broker = broker;
    }

    void location(UUID shipmentId, UUID partnerId, double lat, double lng, Integer heading, Instant at,
                  boolean carrying) {
        send(shipmentId, Map.of("type", "LOCATION", "partnerId", partnerId.toString(), "lat", lat, "lng", lng,
                "heading", heading == null ? -1 : heading, "at", at.toString(), "carrying", carrying));
    }

    void status(UUID shipmentId, String status) {
        send(shipmentId, Map.of("type", "STATUS", "status", status));
    }

    void event(UUID shipmentId, String kind, Map<String, Object> data) {
        send(shipmentId, Map.of("type", kind, "data", data));
    }

    private void send(UUID shipmentId, Map<String, Object> payload) {
        broker.convertAndSend("/topic/shipments/" + shipmentId, (Object) payload);
    }
}
