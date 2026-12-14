package com.dropthepack.shared.logging;

import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * The correlation id that ties one user action together across the browser, the Next.js proxy, this backend and
 * the work it triggers (event listeners, outbound calls). It travels in the {@value #HEADER} header and is kept in
 * the logging MDC under {@value #MDC_REQUEST_ID}.
 */
public final class RequestIds {

    public static final String HEADER = "X-Request-Id";

    public static final String MDC_REQUEST_ID = "requestId";
    public static final String MDC_USER_ID = "userId";
    public static final String MDC_JOB = "job";

    /** Request attribute set by {@link UserMdcFilter} once the JWT is verified. */
    public static final String ATTR_USER_ID = RequestIds.class.getName() + ".userId";
    /** Request attribute set by the exception handler and the 401 entry point: the {@code ErrorCode} returned. */
    public static final String ATTR_ERROR_CODE = RequestIds.class.getName() + ".errorCode";

    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    private RequestIds() {}

    /** The caller's id when it is well-formed (so it cannot inject into logs), otherwise a new one. */
    public static String acceptOrCreate(String incoming) {
        return isValid(incoming) ? incoming : create();
    }

    public static boolean isValid(String id) {
        return id != null && VALID.matcher(id).matches();
    }

    public static String create() {
        return UUID.randomUUID().toString();
    }

    /** The id of the request (or job) running on this thread, or null outside one. */
    public static String current() {
        return MDC.get(MDC_REQUEST_ID);
    }
}
