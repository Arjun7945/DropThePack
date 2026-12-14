package com.dropthepack.routing.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stops calling a Google API for a while after it answered "quota used up" or "not allowed" (a demo key allows 100
 * calls a day per API). Without this every click would wait for another refusal. One per API.
 */
final class GoogleQuota {

    private static final Logger log = LoggerFactory.getLogger(GoogleQuota.class);
    private static final Duration PAUSE = Duration.ofMinutes(10);

    private final String api;
    private final Clock clock;
    private volatile Instant pausedUntil = Instant.MIN;

    GoogleQuota(String api, Clock clock) {
        this.api = api;
        this.clock = clock;
    }

    boolean paused() {
        return clock.instant().isBefore(pausedUntil);
    }

    /** Call with the HTTP status of a refused request. */
    void refused(int status) {
        if (status == 429 || status == 403) {
            pausedUntil = clock.instant().plus(PAUSE);
            log.warn("{} refused the key (HTTP {}: {}). Not asking again for {} minutes.", api, status,
                    status == 429 ? "quota used up" : "API not allowed for this key", PAUSE.toMinutes());
        }
    }
}
