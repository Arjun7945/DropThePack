package com.dropthepack.shared.logging;

import com.dropthepack.shared.web.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Receives errors the browser hit (failed uploads, unreachable server, page crashes, socket failures) so they land
 * in the same log stream as the server side, under logger {@code client.browser}. Public, because many failures
 * happen before sign-in; rate-limited per client IP, and every field is length-capped and flattened to one line.
 */
@RestController
@RequestMapping("/api/v1/client-logs")
class ClientLogController {

    private static final Logger log = LoggerFactory.getLogger("client.browser");

    private final RateLimiter rateLimiter;

    ClientLogController(RateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    /**
     * One browser-side problem.
     *
     * @param level      {@code error} or {@code warn}
     * @param kind       what failed, e.g. {@code api}, {@code upload}, {@code realtime}, {@code crash}
     * @param message    what the browser saw
     * @param requestId  the id of the failed API call, when there was one, to join it with the server-side lines
     * @param page       the page path (no query string)
     * @param status     the HTTP status of the failed call; 0 when the browser blocked or lost it (CORS, offline)
     * @param errorCode  the API error code, when there was one
     */
    record ClientLog(
            @NotBlank @Pattern(regexp = "error|warn") String level,
            @NotBlank @Size(max = 32) @Pattern(regexp = "[a-z-]+") String kind,
            @NotBlank @Size(max = 2000) String message,
            @Size(max = 64) String requestId,
            @Size(max = 300) String page,
            @Min(0) @Max(599) Integer status,
            @Size(max = 64) String errorCode) {}

    @PostMapping
    ResponseEntity<Void> report(@Valid @RequestBody ClientLog entry, HttpServletRequest request) {
        rateLimiter.check("client-logs", request.getRemoteAddr(), 30, Duration.ofMinutes(1));
        try {
            MDC.put("client.kind", entry.kind());
            putIfPresent("client.page", LogSanitizer.path(entry.page()));
            putIfPresent("client.failedRequestId", RequestIds.isValid(entry.requestId()) ? entry.requestId() : null);
            putIfPresent("client.status", entry.status() == null ? null : entry.status().toString());
            putIfPresent("client.errorCode", LogSanitizer.text(entry.errorCode(), 64));
            putIfPresent("client.userAgent", LogSanitizer.text(request.getHeader("User-Agent"), 200));
            String message = "Browser " + entry.kind() + ": " + LogSanitizer.text(entry.message(), 2000);
            if ("error".equals(entry.level())) {
                log.error(message);
            } else {
                log.warn(message);
            }
        } finally {
            for (String key : new String[] {"client.kind", "client.page", "client.failedRequestId", "client.status",
                    "client.errorCode", "client.userAgent"}) {
                MDC.remove(key);
            }
        }
        return ResponseEntity.noContent().build();
    }

    private static void putIfPresent(String key, String value) {
        if (value != null && !value.isBlank()) {
            MDC.put(key, value);
        }
    }
}
