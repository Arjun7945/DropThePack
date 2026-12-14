package com.dropthepack.identity.internal;

import com.dropthepack.shared.crypto.SecureCodes;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development KYC: the "consent page" is the callback itself and every session verifies. */
@Component
@ConditionalOnProperty(name = "dtp.integrations.kyc", havingValue = "fake", matchIfMissing = true)
class FakeKycProvider implements KycProvider {

    @Override
    public Session createSession(String redirectUrl) {
        String id = "fake-" + UUID.randomUUID();
        String sep = redirectUrl.contains("?") ? "&" : "?";
        return new Session(id, redirectUrl + sep + "id=" + id + "&success=true");
    }

    @Override
    public VerifiedIdentity fetchIdentity(String sessionId) {
        return new VerifiedIdentity(null, LocalDate.of(2000, 1, 1), "XXXX-XXXX-" + SecureCodes.numeric(4));
    }
}
