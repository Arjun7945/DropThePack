package com.dropthepack.identity.internal;

import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/kyc")
class KycController {

    private final KycService kyc;
    private final DtpProperties props;

    KycController(KycService kyc, DtpProperties props) {
        this.kyc = kyc;
        this.props = props;
    }

    @GetMapping
    KycService.KycView status() {
        return kyc.status(CurrentUser.id());
    }

    @PostMapping("/digilocker/session")
    KycProvider.Session startDigiLocker() {
        return kyc.startDigiLocker(CurrentUser.id());
    }

    /** Public: DigiLocker (via the aggregator) redirects the user's browser here; we send them back to the web app. */
    @GetMapping("/digilocker/callback")
    ResponseEntity<Void> callback(@RequestParam("id") String sessionId,
                                  @RequestParam(value = "success", defaultValue = "false") boolean success) {
        KycVerification.Status status = kyc.completeDigiLocker(sessionId, success);
        URI back = UriComponentsBuilder.fromUriString(props.webAppUrl()).path("/account/kyc")
                .queryParam("status", status.name()).build().toUri();
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(back).build();
    }

    @PostMapping("/manual")
    KycService.KycView manual(@Valid @RequestBody ManualRequest req) {
        kyc.submitManual(CurrentUser.id(), req.docType(), req.mediaId());
        return kyc.status(CurrentUser.id());
    }

    record ManualRequest(@NotNull KycVerification.DocType docType, @NotNull UUID mediaId) {}
}
