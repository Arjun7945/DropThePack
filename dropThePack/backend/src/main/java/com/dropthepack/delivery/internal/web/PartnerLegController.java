package com.dropthepack.delivery.internal.web;

import com.dropthepack.delivery.internal.app.ChainService;
import com.dropthepack.delivery.internal.app.PartnerLegService;
import com.dropthepack.delivery.internal.app.Views;
import com.dropthepack.delivery.internal.domain.SpeedTier;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.idempotency.IdempotencyService;
import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Partner API: find open legs, accept one, give it up, and follow the legs they carry. */
@RestController
@RequestMapping("/api/v1/partner")
class PartnerLegController {

    private final PartnerLegService legs;
    private final ChainService chain;
    private final IdempotencyService idempotency;

    PartnerLegController(PartnerLegService legs, ChainService chain, IdempotencyService idempotency) {
        this.legs = legs;
        this.chain = chain;
        this.idempotency = idempotency;
    }

    record AcceptRequest(@NotNull UUID vehicleId, UUID journeyId, @Valid LatLng drop, @Size(max = 120) String dropLabel,
                         @NotNull Instant expectedArrivalAt) {}

    record ArrivalRequest(@NotNull Instant expectedArrivalAt) {}

    record CancelRequest(@NotBlank @Size(max = 40) String reasonCode, @Size(max = 500) String reasonText,
                         boolean emergency, @Valid LatLng location) {}

    @GetMapping("/feed")
    List<Views.FeedItem> feed(@RequestParam(required = false) Double lat, @RequestParam(required = false) Double lng,
                              @RequestParam(required = false) UUID journeyId) {
        LatLng here = lat == null || lng == null ? null : new LatLng(lat, lng);
        if (here != null && (Math.abs(lat) > 90 || Math.abs(lng) > 180)) {
            here = null;
        }
        return legs.feed(CurrentUser.id(), here, journeyId);
    }

    /**
     * The open board: every new package that still needs a partner, anywhere on the platform.
     * Optional {@code lat}/{@code lng} add a "distance from me" and enable {@code sort=NEAREST}.
     */
    @GetMapping("/board")
    List<Views.BoardItem> board(@RequestParam(required = false) Double lat, @RequestParam(required = false) Double lng,
                                @RequestParam(required = false) SpeedTier tier,
                                @RequestParam(defaultValue = "NEWEST") PartnerLegService.BoardSort sort,
                                @RequestParam(defaultValue = "false") boolean fitsOnly,
                                @RequestParam(defaultValue = "60") int limit) {
        LatLng here = lat == null || lng == null || Math.abs(lat) > 90 || Math.abs(lng) > 180 ? null : new LatLng(lat, lng);
        return legs.board(CurrentUser.id(), here, tier == null ? null : tier.name(), sort, fitsOnly, limit);
    }

    @GetMapping("/legs/{segmentId}/preview")
    Views.LegPreview preview(@PathVariable UUID segmentId, @RequestParam(required = false) UUID journeyId) {
        return legs.preview(CurrentUser.id(), segmentId, journeyId);
    }

    @PostMapping("/legs/{segmentId}/accept")
    ChainService.AcceptResult accept(@PathVariable UUID segmentId, @Valid @RequestBody AcceptRequest req,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        UUID me = CurrentUser.id();
        return idempotency.execute(me, key, "leg.accept", ChainService.AcceptResult.class,
                () -> chain.accept(me, segmentId,
                        new ChainService.AcceptCommand(req.vehicleId(), req.journeyId(), req.drop(), req.dropLabel(),
                                req.expectedArrivalAt())));
    }

    /** The road, distance and arrival time of this leg for one vehicle and drop point, before accepting it. */
    @GetMapping("/legs/{segmentId}/estimate")
    Views.LegEstimate estimate(@PathVariable UUID segmentId, @RequestParam UUID vehicleId,
                               @RequestParam(required = false) UUID journeyId,
                               @RequestParam(required = false) Double dropLat,
                               @RequestParam(required = false) Double dropLng) {
        LatLng drop = dropLat == null || dropLng == null ? null : new LatLng(dropLat, dropLng);
        return legs.estimate(CurrentUser.id(), segmentId, vehicleId, journeyId, drop);
    }

    @PostMapping("/my-legs/{segmentId}/expected-arrival")
    Views.PartnerLeg expectedArrival(@PathVariable UUID segmentId, @Valid @RequestBody ArrivalRequest req) {
        UUID me = CurrentUser.id();
        chain.changeExpectedArrival(me, segmentId, req.expectedArrivalAt());
        return legs.myLeg(me, segmentId);
    }

    @PostMapping("/legs/{segmentId}/cancel")
    Views.PartnerLeg cancel(@PathVariable UUID segmentId, @Valid @RequestBody CancelRequest req) {
        UUID me = CurrentUser.id();
        chain.partnerCancel(me, segmentId,
                new ChainService.CancelCommand(req.reasonCode(), req.reasonText(), req.emergency(), req.location()));
        return legs.myLeg(me, segmentId);
    }

    @GetMapping("/my-legs")
    List<Views.PartnerLeg> myLegs(@RequestParam(defaultValue = "current") String scope) {
        return legs.myLegs(CurrentUser.id(), !"past".equals(scope));
    }

    @GetMapping("/my-legs/{segmentId}")
    Views.PartnerLeg myLeg(@PathVariable UUID segmentId) {
        return legs.myLeg(CurrentUser.id(), segmentId);
    }
}
