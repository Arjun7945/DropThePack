package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.internal.domain.ShipmentEvent;
import com.dropthepack.delivery.internal.domain.ShipmentEventRepository;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Writes the human-readable shipment timeline (sender "Activity" tab and support audit). */
@Component
public class Timeline {

    private final ShipmentEventRepository events;
    private final ObjectMapper mapper;

    Timeline(ShipmentEventRepository events, ObjectMapper mapper) {
        this.events = events;
        this.mapper = mapper;
    }

    public void add(UUID shipmentId, String type, UUID actorId, String message) {
        add(shipmentId, type, actorId, message, Map.of());
    }

    public void add(UUID shipmentId, String type, UUID actorId, String message, Map<String, ?> payload) {
        events.save(new ShipmentEvent(shipmentId, type, actorId, message, mapper.writeValueAsString(payload)));
    }
}
