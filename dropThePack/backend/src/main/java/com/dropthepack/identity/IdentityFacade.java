package com.dropthepack.identity;

import java.util.Optional;
import java.util.UUID;

/** What other modules may ask the identity module. */
public interface IdentityFacade {

    Optional<UserSummary> find(UUID userId);

    UserSummary get(UUID userId);

    /** Decrypted E.164 phone number. Only call when the caller is allowed to reveal it. */
    String phone(UUID userId);

    void grantRole(UUID userId, String role);

    void revokeRole(UUID userId, String role);
}
