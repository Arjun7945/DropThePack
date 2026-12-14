package com.dropthepack.tracking.internal;

import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.security.CurrentUser;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TrackingController {

    private final TrackingService tracking;
    private final DeliveryFacade delivery;
    private final RateLimiter rateLimiter;

    TrackingController(TrackingService tracking, DeliveryFacade delivery, RateLimiter rateLimiter) {
        this.tracking = tracking;
        this.delivery = delivery;
        this.rateLimiter = rateLimiter;
    }

    record PingInput(@NotNull @Valid LatLng point, Float accuracyM, Float speedMps,
                     @Min(0) @Max(359) Integer headingDeg, @NotNull Instant recordedAt) {}

    record PingBatch(@NotEmpty @Size(max = 60) List<@Valid PingInput> points) {}

    /** What the receiver's tracking page shows. No ids, no phone numbers, a coarse location only. */
    record PublicTracking(String publicCode, String status, String senderName, String pickupLabel, String dropLabel,
                          LatLng approxLocation, Instant eta, String partnerFirstName, String partnerVehicle,
                          String deliveryPhotoUrl, Instant deliveredAt) {}

    @PostMapping("/api/v1/tracking/pings")
    TrackingService.IngestResult pings(@Valid @RequestBody PingBatch batch) {
        return tracking.ingest(CurrentUser.id(), batch.points().stream()
                .map(p -> new TrackingService.Ping(p.point(), p.accuracyM(), p.speedMps(), p.headingDeg(), p.recordedAt()))
                .toList());
    }

    /** Where the partners of a running shipment are now, so the map is right before the first live update arrives. */
    @GetMapping("/api/v1/tracking/shipments/{shipmentId}/positions")
    List<TrackingService.LivePosition> positions(@PathVariable UUID shipmentId) {
        if (delivery.relation(shipmentId, CurrentUser.id()) == DeliveryFacade.Relation.NONE) {
            throw ApiException.notFound("Shipment");
        }
        return tracking.positions(shipmentId);
    }

    @GetMapping("/api/v1/track/{token}")
    PublicTracking track(@PathVariable String token, HttpServletRequest request) {
        rateLimiter.check("public-track", request.getRemoteAddr(), 60, Duration.ofMinutes(1));
        DeliveryFacade.ReceiverView v = delivery.receiverView(token)
                .orElseThrow(() -> ApiException.notFound("Tracking link"));
        return new PublicTracking(v.publicCode(), v.status(), v.senderName(), v.pickupLabel(), v.dropLabel(),
                v.approxLocation(), v.eta(), v.finalPartnerFirstName(), v.finalVehicle(), v.closingPhotoUrl(),
                v.deliveredAt());
    }
}
