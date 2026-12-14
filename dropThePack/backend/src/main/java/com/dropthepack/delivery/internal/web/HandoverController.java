package com.dropthepack.delivery.internal.web;

import com.dropthepack.delivery.internal.app.HandoverService;
import com.dropthepack.delivery.internal.domain.PackageCondition;
import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Handover API for pickup, relay and final delivery. */
@RestController
@RequestMapping("/api/v1/handovers/{id}")
class HandoverController {

    private final HandoverService handovers;

    HandoverController(HandoverService handovers) {
        this.handovers = handovers;
    }

    record CodeRequest(@NotBlank @Pattern(regexp = "\\d{6}") String code) {}

    record ConditionRequest(@NotNull PackageCondition condition, @Size(max = 500) String notes,
                            @NotEmpty @Size(max = 5) List<@NotNull UUID> photoMediaIds,
                            @Size(max = 5) List<@NotNull UUID> issuePhotoMediaIds) {}

    record PhotoRequest(@NotNull UUID mediaId) {}

    record UnavailableRequest(@Size(max = 500) String notes, UUID photoMediaId) {}

    @GetMapping
    HandoverService.HandoverState get(@PathVariable UUID id) {
        return handovers.get(CurrentUser.id(), id);
    }

    @PostMapping("/code/refresh")
    HandoverService.HandoverState refreshCode(@PathVariable UUID id) {
        return handovers.refreshCode(CurrentUser.id(), id);
    }

    @PostMapping("/verify")
    HandoverService.HandoverState verify(@PathVariable UUID id, @Valid @RequestBody CodeRequest req) {
        return CheckResults.orThrow(handovers.verifyCode(CurrentUser.id(), id, req.code()));
    }

    @PostMapping("/condition")
    HandoverService.HandoverState condition(@PathVariable UUID id, @Valid @RequestBody ConditionRequest req) {
        return handovers.recordCondition(CurrentUser.id(), id, req.condition(), req.notes(), req.photoMediaIds(),
                req.issuePhotoMediaIds());
    }

    @PostMapping("/confirm")
    HandoverService.HandoverState confirm(@PathVariable UUID id) {
        return handovers.confirm(CurrentUser.id(), id);
    }

    @PostMapping("/closing-photo")
    HandoverService.HandoverState closingPhoto(@PathVariable UUID id, @Valid @RequestBody PhotoRequest req) {
        return handovers.closingPhoto(CurrentUser.id(), id, req.mediaId());
    }

    @PostMapping("/otp")
    HandoverService.OtpSent sendOtp(@PathVariable UUID id) {
        return handovers.sendOtp(CurrentUser.id(), id);
    }

    @PostMapping("/deliver")
    HandoverService.HandoverState deliver(@PathVariable UUID id, @Valid @RequestBody CodeRequest req) {
        return CheckResults.orThrow(handovers.deliver(CurrentUser.id(), id, req.code()));
    }

    @PostMapping("/receiver-unavailable")
    HandoverService.HandoverState receiverUnavailable(@PathVariable UUID id,
                                                      @Valid @RequestBody(required = false) UnavailableRequest req) {
        return handovers.receiverUnavailable(CurrentUser.id(), id, req == null ? null : req.notes(),
                req == null ? null : req.photoMediaId());
    }
}
