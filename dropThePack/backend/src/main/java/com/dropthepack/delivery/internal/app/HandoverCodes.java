package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.internal.domain.Handover;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.Hasher;
import com.dropthepack.shared.crypto.SecureCodes;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Six-digit handover codes. Pickup and relay codes are kept encrypted so the giver can show them again;
 * the receiver's OTP is kept only as a hash. Hashes are bound to the handover id so a code from one
 * handover never opens another.
 */
@Component
public class HandoverCodes {

    private static final int DIGITS = 6;

    private final FieldCipher cipher;
    private final Hasher hasher;
    private final DtpProperties props;
    private final Clock clock;

    HandoverCodes(FieldCipher cipher, Hasher hasher, DtpProperties props, Clock clock) {
        this.cipher = cipher;
        this.hasher = hasher;
        this.props = props;
        this.clock = clock;
    }

    /** Issues a fresh code valid until the handover's scheduled time plus the code TTL. */
    public void issue(Handover h) {
        Instant now = clock.instant();
        Instant base = h.getScheduledAt() != null && h.getScheduledAt().isAfter(now) ? h.getScheduledAt() : now;
        String code = SecureCodes.numeric(DIGITS);
        h.issueCode(cipher.encrypt(code), hasher.hmac(purpose(h), code), now, base.plus(props.rules().codeTtl()));
    }

    /** The plain code for the giver, or null when none is live. */
    public String reveal(Handover h) {
        return h.getCodeEnc() == null ? null : cipher.decrypt(h.getCodeEnc());
    }

    public boolean matches(Handover h, String candidate) {
        return candidate != null && candidate.matches("\\d{" + DIGITS + "}")
                && hasher.matches(purpose(h), candidate, h.getCodeHash());
    }

    /** Creates a receiver OTP, stores only its hash, and returns the plain value for the SMS. */
    public String issueOtp(Handover h) {
        String otp = SecureCodes.numeric(DIGITS);
        Instant now = clock.instant();
        h.otpSent(hasher.hmac(purpose(h), otp), now, now.plus(props.rules().otpTtl()));
        return otp;
    }

    public boolean expired(Handover h) {
        return h.getCodeExpiresAt() != null && clock.instant().isAfter(h.getCodeExpiresAt());
    }

    private static String purpose(Handover h) {
        return "handover:" + h.getId();
    }
}
