package com.dropthepack.shared.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every HTTP request a correlation id and writes exactly one line when it finishes: method, path (secrets
 * masked), status, duration, user, client IP and error code. Bodies and headers are never logged.
 *
 * <p>Runs just after Spring's {@code ForwardedHeaderFilter} (so the client IP is the real one) and before Spring
 * Security (so rejected requests are logged too). The fields go into the MDC, which makes them separate JSON fields
 * in the structured (Docker) log format.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger("http.request");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = RequestIds.acceptOrCreate(request.getHeader(RequestIds.HEADER));
        MDC.put(RequestIds.MDC_REQUEST_ID, requestId);
        response.setHeader(RequestIds.HEADER, requestId);
        long start = System.nanoTime();
        Throwable failure = null;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException | Error e) {
            failure = e;
            throw e;
        } finally {
            try {
                logCompletion(request, response, start, failure);
            } finally {
                MDC.clear();
            }
        }
    }

    private void logCompletion(HttpServletRequest request, HttpServletResponse response, long start, Throwable failure) {
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        int status = failure != null && response.getStatus() < 500 ? 500 : response.getStatus();
        String path = LogSanitizer.path(request.getRequestURI());
        Object userId = request.getAttribute(RequestIds.ATTR_USER_ID);
        Object errorCode = request.getAttribute(RequestIds.ATTR_ERROR_CODE);

        MDC.put("http.method", request.getMethod());
        MDC.put("http.path", path);
        MDC.put("http.status", Integer.toString(status));
        MDC.put("durationMs", Long.toString(durationMs));
        MDC.put("clientIp", request.getRemoteAddr());
        if (userId != null) {
            MDC.put(RequestIds.MDC_USER_ID, userId.toString());
        }
        if (errorCode != null) {
            MDC.put("errorCode", errorCode.toString());
        }

        Level level = levelFor(request, path, status);
        if (!log.isEnabledForLevel(level)) {
            return;
        }
        String message = errorCode == null
                ? String.format("%s %s -> %d (%d ms)", request.getMethod(), path, status, durationMs)
                : String.format("%s %s -> %d %s (%d ms)", request.getMethod(), path, status, errorCode, durationMs);
        log.atLevel(level).log(message);
    }

    private static Level levelFor(HttpServletRequest request, String path, int status) {
        if (status >= 500) {
            return Level.ERROR;
        }
        if (status == 401 || status == 404) {
            return Level.INFO; // an expired session that renews itself, or an address that does not exist: nothing to fix
        }
        if (status >= 400) {
            return Level.WARN;
        }
        if ("OPTIONS".equals(request.getMethod()) || path.startsWith("/actuator/")) {
            return Level.DEBUG;
        }
        return Level.INFO;
    }
}
