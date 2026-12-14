package com.dropthepack.support.internal;

import com.dropthepack.delivery.DeliveryEvents;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Opens incidents automatically for situations support should look at. */
@Component
class SupportListeners {

    private final IncidentService incidents;

    SupportListeners(IncidentService incidents) {
        this.incidents = incidents;
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ReplacementStalled e) {
        incidents.openSystemIncident(e.shipmentId(), null, null, "SYSTEM", "REPLACEMENT_STALLED",
                "No partner has taken the replacement leg despite a bonus. Arrange a pickup manually.");
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ConditionIssueReported e) {
        String type = "OPENED_TAMPERED".equals(e.condition()) ? "TAMPERING" : "DAMAGE";
        incidents.openSystemIncident(e.shipmentId(), e.handoverId(), e.reporterId(), "PARTNER", type,
                "Reported at handover: " + e.condition() + (e.notes() == null ? "" : " — " + e.notes()));
    }
}
