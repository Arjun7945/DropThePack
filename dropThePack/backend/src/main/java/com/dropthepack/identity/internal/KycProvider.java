package com.dropthepack.identity.internal;

import java.time.LocalDate;

/** DigiLocker access through an authorised aggregator. Only masked data is ever returned to us. */
interface KycProvider {

    /** Starts a consent session; the user is sent to {@code redirectUrl} afterwards. */
    Session createSession(String redirectUrl);

    /** Reads the verified identity once the user has consented. */
    VerifiedIdentity fetchIdentity(String sessionId);

    record Session(String id, String consentUrl) {}

    record VerifiedIdentity(String name, LocalDate dateOfBirth, String maskedDocNumber) {}
}
