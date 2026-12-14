package com.dropthepack.shared.web;

import java.util.Map;

/**
 * The single error body shape returned by every endpoint. {@code requestId} is the request's correlation id (also in
 * the {@code X-Request-Id} header): quote it to find the request in the logs.
 */
public record ApiError(String code, String message, Map<String, Object> details, String requestId) {}
