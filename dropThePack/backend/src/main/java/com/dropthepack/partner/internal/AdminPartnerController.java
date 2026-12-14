package com.dropthepack.partner.internal;

import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
class AdminPartnerController {

    private final PartnerService partners;

    AdminPartnerController(PartnerService partners) {
        this.partners = partners;
    }

    @GetMapping("/partners")
    List<PartnerService.PartnerAdminRow> list(@RequestParam(defaultValue = "PENDING") PartnerProfile.ApprovalStatus status) {
        return partners.listByStatus(status);
    }

    @PostMapping("/partners/{id}/decision")
    void decide(@PathVariable UUID id, @jakarta.validation.Valid @RequestBody Decision d) {
        partners.adminDecide(CurrentUser.id(), id, d.action(), d.note());
    }

    @PostMapping("/vehicles/{id}/verify")
    void verifyVehicle(@PathVariable UUID id) {
        partners.verifyVehicle(CurrentUser.id(), id);
    }

    record Decision(@NotBlank @Pattern(regexp = "APPROVE|SUSPEND|REJECT") String action, String note) {}
}
