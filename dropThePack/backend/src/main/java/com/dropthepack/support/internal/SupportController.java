package com.dropthepack.support.internal;

import com.dropthepack.shared.security.CurrentUser;
import com.dropthepack.shared.web.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SupportController {

    private final IncidentService incidents;
    private final RateLimiter rateLimiter;

    SupportController(IncidentService incidents, RateLimiter rateLimiter) {
        this.incidents = incidents;
        this.rateLimiter = rateLimiter;
    }

    record IncidentRequest(@NotNull UUID shipmentId, UUID handoverId, @NotBlank String type,
                           @NotBlank @Size(max = 1000) String description, @Size(max = 5) List<@NotNull UUID> photoMediaIds) {}

    record ReceiverReport(@NotBlank String type, @NotBlank @Size(max = 1000) String description) {}

    record UpdateRequest(@NotBlank String status, @Size(max = 1000) String resolution, boolean assignToMe) {}

    @PostMapping("/api/v1/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    IncidentService.Incident report(@Valid @RequestBody IncidentRequest req) {
        rateLimiter.check("incident", CurrentUser.id().toString(), 10, Duration.ofHours(1));
        return incidents.report(CurrentUser.id(), req.shipmentId(), req.handoverId(), req.type(), req.description(),
                req.photoMediaIds());
    }

    @GetMapping("/api/v1/incidents")
    List<IncidentService.Incident> forShipment(@RequestParam UUID shipmentId) {
        return incidents.forShipment(CurrentUser.id(), shipmentId, false);
    }

    @PostMapping("/api/v1/track/{token}/report")
    @ResponseStatus(HttpStatus.CREATED)
    void receiverReport(@PathVariable String token, @Valid @RequestBody ReceiverReport req, HttpServletRequest http) {
        rateLimiter.check("receiver-report", http.getRemoteAddr(), 5, Duration.ofHours(1));
        incidents.reportAsReceiver(token, req.type(), req.description());
    }

    @GetMapping("/api/v1/admin/incidents")
    List<IncidentService.Incident> adminList(@RequestParam(defaultValue = "OPEN") String status) {
        return incidents.byStatus(status);
    }

    @GetMapping("/api/v1/admin/shipments/{shipmentId}/incidents")
    List<IncidentService.Incident> adminForShipment(@PathVariable UUID shipmentId) {
        return incidents.forShipment(CurrentUser.id(), shipmentId, true);
    }

    @PostMapping("/api/v1/admin/incidents/{id}")
    IncidentService.Incident update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest req) {
        return incidents.update(CurrentUser.id(), id, req.status(), req.resolution(), req.assignToMe());
    }

    @GetMapping("/api/v1/admin/stats")
    Map<String, Object> stats() {
        return incidents.stats();
    }
}
