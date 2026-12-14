package com.dropthepack.shared.web;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * In-memory token buckets keyed by (rule, subject), for OTP sends, code entry and accept taps.
 * For several app instances, swap the cache for a Redis-backed Bucket4j proxy manager.
 */
@Component
public class RateLimiter {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(1))
            .maximumSize(200_000)
            .build();

    /** Throws {@link ErrorCode#RATE_LIMITED} when {@code subject} exceeded {@code capacity} per {@code period}. */
    public void check(String rule, String subject, int capacity, Duration period) {
        Bucket bucket = buckets.get(rule + ":" + subject, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(capacity).refillIntervally(capacity, period).build())
                .build());
        if (!bucket.tryConsume(1)) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "Too many attempts. Please wait and try again.");
        }
    }
}
