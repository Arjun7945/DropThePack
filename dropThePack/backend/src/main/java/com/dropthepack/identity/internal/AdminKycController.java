package com.dropthepack.identity.internal;

import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Staff review of manually uploaded identity documents. Secured by the /api/v1/admin/** rule. */
@RestController
@RequestMapping("/api/v1/admin/kyc")
class AdminKycController {

    private final KycService kyc;

    AdminKycController(KycService kyc) {
        this.kyc = kyc;
    }

    @GetMapping
    List<KycService.PendingKyc> pending() {
        return kyc.pending();
    }

    @PostMapping("/{kycId}/decision")
    void decide(@PathVariable UUID kycId, @jakarta.validation.Valid @RequestBody Decision d) {
        kyc.decide(CurrentUser.id(), kycId, d.approve(), d.reason(), d.verifiedName());
    }

    record Decision(boolean approve, @Size(max = 200) String reason, @Size(max = 120) String verifiedName) {}
}
