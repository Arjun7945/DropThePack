package com.dropthepack.delivery.internal.web;

import com.dropthepack.delivery.internal.app.AdminDeliveryService;
import com.dropthepack.delivery.internal.app.ShipmentService;
import com.dropthepack.delivery.internal.app.Views;
import com.dropthepack.shared.security.CurrentUser;
import com.dropthepack.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Support console endpoints (ADMIN or SUPPORT, enforced by the security filter chain). */
@RestController
@RequestMapping("/api/v1/admin")
class AdminDeliveryController {

    private final AdminDeliveryService admin;
    private final ShipmentService shipments;

    AdminDeliveryController(AdminDeliveryService admin, ShipmentService shipments) {
        this.admin = admin;
        this.shipments = shipments;
    }

    record ReviewRequest(boolean emergencyConfirmed, @Size(max = 500) String note) {}

    @GetMapping("/shipments")
    PageResponse<Views.ShipmentSummary> list(@RequestParam(required = false) String status,
                                             @RequestParam(defaultValue = "false") boolean stuck,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "30") int size) {
        return admin.shipments(status, stuck, page, size);
    }

    @GetMapping("/shipments/by-code/{code}")
    Views.ShipmentDetail byCode(@PathVariable String code) {
        return admin.byCode(code);
    }

    @GetMapping("/shipments/{id}")
    Views.ShipmentDetail get(@PathVariable UUID id) {
        return shipments.get(CurrentUser.id(), id);
    }

    @GetMapping("/shipments/{id}/timeline")
    List<Views.TimelineEntry> timeline(@PathVariable UUID id) {
        return shipments.timeline(CurrentUser.id(), id);
    }

    @GetMapping("/cancellations")
    List<AdminDeliveryService.CancellationView> cancellations(@RequestParam(defaultValue = "PENDING_REVIEW") String status) {
        return admin.cancellations(status);
    }

    @PostMapping("/cancellations/{id}/review")
    AdminDeliveryService.CancellationView review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest req) {
        return admin.review(CurrentUser.id(), id, req.emergencyConfirmed(), req.note());
    }
}
