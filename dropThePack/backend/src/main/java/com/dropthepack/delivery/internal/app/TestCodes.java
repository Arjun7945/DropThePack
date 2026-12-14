package com.dropthepack.delivery.internal.app;

import com.dropthepack.shared.config.DtpProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * While SMS are only written to the log (development), remembers each receiver OTP so the partner's screen can show
 * it. With a real SMS provider, or in production, it keeps nothing and answers nothing.
 */
@Component
class TestCodes {

    private final boolean enabled;
    private final Cache<UUID, String> codes;

    TestCodes(DtpProperties props) {
        this.enabled = props.showsTestCodes();
        this.codes = Caffeine.newBuilder().expireAfterWrite(props.rules().otpTtl()).maximumSize(1_000).build();
    }

    void remember(UUID handoverId, String otp) {
        if (enabled) {
            codes.put(handoverId, otp);
        }
    }

    /** Null unless this is a development server and the code is recent. */
    String of(UUID handoverId) {
        return enabled ? codes.getIfPresent(handoverId) : null;
    }
}
