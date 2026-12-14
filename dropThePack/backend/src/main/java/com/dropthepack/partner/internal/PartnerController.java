package com.dropthepack.partner.internal;

import com.dropthepack.partner.JourneyView;
import com.dropthepack.partner.LastLocation;
import com.dropthepack.partner.VehicleView;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/partner")
class PartnerController {

    static final String VEHICLE_TYPES = "WALK|BICYCLE|MOTORBIKE|SCOOTER|CAR|VAN|BUS|TRAIN";

    private final PartnerService partners;

    PartnerController(PartnerService partners) {
        this.partners = partners;
    }

    @GetMapping("/me")
    PartnerService.PartnerMe me() {
        return partners.me(CurrentUser.id());
    }

    /**
     * Register as a delivery partner, or update carrying capacity. Answers with the same shape as {@code GET /me}
     * (profile, vehicles, location), because the app replaces its copy of it with this response.
     */
    @PostMapping("/apply")
    PartnerService.PartnerMe apply(@Valid @RequestBody CapacityRequest req) {
        UUID me = CurrentUser.id();
        partners.apply(me, req.defaultMode(), req.maxWeightG(), req.maxLengthMm(), req.maxWidthMm(),
                req.maxHeightMm(), req.maxParcels(), req.handlingLimits());
        return partners.me(me);
    }

    @PutMapping("/capacity")
    PartnerService.PartnerMe capacity(@Valid @RequestBody CapacityRequest req) {
        return apply(req);
    }

    @GetMapping("/vehicles")
    List<VehicleView> vehicles() {
        return partners.vehicleViews(CurrentUser.id());
    }

    @PostMapping("/vehicles")
    VehicleView addVehicle(@Valid @RequestBody VehicleRequest req) {
        return partners.addVehicle(CurrentUser.id(), req.type(), req.name(), req.regNumber(), req.color());
    }

    @PatchMapping("/vehicles/{id}")
    VehicleView updateVehicle(@PathVariable UUID id, @Valid @RequestBody VehicleRequest req) {
        return partners.updateVehicle(CurrentUser.id(), id, req.type(), req.name(), req.regNumber(), req.color());
    }

    @DeleteMapping("/vehicles/{id}")
    void removeVehicle(@PathVariable UUID id) {
        partners.removeVehicle(CurrentUser.id(), id);
    }

    @GetMapping("/journeys")
    List<JourneyView> journeys() {
        return partners.myJourneys(CurrentUser.id());
    }

    @PostMapping("/journeys")
    JourneyView planJourney(@Valid @RequestBody JourneyRequest req) {
        return partners.planJourney(CurrentUser.id(), req.vehicleId(), req.origin(), req.destination(),
                req.originLabel(), req.destinationLabel(), req.departureAt(), req.mode());
    }

    @PostMapping("/journeys/{id}/start")
    JourneyView start(@PathVariable UUID id) {
        return partners.changeJourney(CurrentUser.id(), id, PartnerJourney.Status.IN_PROGRESS);
    }

    @PostMapping("/journeys/{id}/complete")
    JourneyView complete(@PathVariable UUID id) {
        return partners.changeJourney(CurrentUser.id(), id, PartnerJourney.Status.COMPLETED);
    }

    @PostMapping("/journeys/{id}/cancel")
    JourneyView cancel(@PathVariable UUID id) {
        return partners.changeJourney(CurrentUser.id(), id, PartnerJourney.Status.CANCELLED);
    }

    @PutMapping("/availability")
    LastLocation availability(@Valid @RequestBody AvailabilityRequest req) {
        return partners.setAvailability(CurrentUser.id(), req.available(), req.point(), req.placeLabel());
    }

    /** Sent every couple of minutes while the app is open and the partner is on duty; answers whether they still are. */
    @PostMapping("/availability/ping")
    LastLocation stillOnDuty(@Valid @RequestBody DutyPing req) {
        return partners.stillOnDuty(CurrentUser.id(), req.point());
    }

    record CapacityRequest(@NotNull PartnerProfile.Mode defaultMode,
                           @Min(100) @Max(30000) int maxWeightG,
                           @Min(10) @Max(3000) int maxLengthMm,
                           @Min(10) @Max(3000) int maxWidthMm,
                           @Min(10) @Max(3000) int maxHeightMm,
                           @Min(1) @Max(20) int maxParcels,
                           @Size(max = 300) String handlingLimits) {}

    record VehicleRequest(@NotBlank @Pattern(regexp = VEHICLE_TYPES) String type,
                          @Size(max = 80) String name,
                          @Pattern(regexp = "^$|^[A-Za-z]{2}[ -]?[0-9]{1,2}[ -]?[A-Za-z]{0,3}[ -]?[0-9]{1,4}$",
                                  message = "is not a valid registration number") String regNumber,
                          @Size(max = 30) String color) {}

    record JourneyRequest(UUID vehicleId,
                          @Pattern(regexp = VEHICLE_TYPES) String mode,
                          @NotNull @Valid LatLng origin,
                          @NotNull @Valid LatLng destination,
                          @Size(max = 120) String originLabel,
                          @Size(max = 120) String destinationLabel,
                          @NotNull Instant departureAt) {}

    /** {@code placeLabel}: set when {@code point} is a place the partner chose rather than where they are. */
    record AvailabilityRequest(boolean available, @Valid LatLng point, @Size(max = 120) String placeLabel) {}

    record DutyPing(@Valid LatLng point) {}
}
