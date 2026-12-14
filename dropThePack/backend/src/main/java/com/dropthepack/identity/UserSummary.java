package com.dropthepack.identity;

import java.util.Set;
import java.util.UUID;

public record UserSummary(UUID id, String fullName, UUID photoMediaId, String kycStatus, Set<String> roles) {

    public boolean kycVerified() {
        return "VERIFIED".equals(kycStatus);
    }
}
