package com.dropthepack.shared.logging;

import java.util.regex.Pattern;

/** Keeps secrets and control characters out of log lines. */
public final class LogSanitizer {

    /**
     * Path segments that are credentials: signed media URLs, public tracking tokens and the KYC callback reference.
     * The prefix is kept so the line still says which endpoint was called.
     */
    private static final Pattern SECRET_SEGMENT = Pattern.compile(
            "^(/api/v1/(?:media/local|track|kyc/digilocker/callback))/[^/]+");

    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\t]]");

    private LogSanitizer() {}

    /** The request path with token segments replaced by {@code ***}. Never includes the query string. */
    public static String path(String uri) {
        if (uri == null || uri.isEmpty()) {
            return "/";
        }
        int q = uri.indexOf('?');
        String path = q >= 0 ? uri.substring(0, q) : uri;
        return SECRET_SEGMENT.matcher(path).replaceFirst("$1/***");
    }

    /** Free text from outside (browser reports): single line, at most {@code max} characters. */
    public static String text(String value, int max) {
        if (value == null) {
            return null;
        }
        String flat = CONTROL.matcher(value).replaceAll(" ").strip();
        return flat.length() <= max ? flat : flat.substring(0, max) + "…";
    }
}
