package com.dropthepack.shared.logging;

import java.io.IOException;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Logs every call to an outside provider (Google, Razorpay, MSG91, Setu): host, path without the query string
 * (which can carry keys), status and duration. Headers and bodies are never logged. The line carries the request
 * id of the user action that made the call.
 */
public class OutboundLoggingInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger("http.outbound");

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        URI uri = request.getURI();
        String target = uri.getHost() + (uri.getPath() == null ? "" : uri.getPath());
        long start = System.nanoTime();
        try {
            ClientHttpResponse response = execution.execute(request, body);
            int status = response.getStatusCode().value();
            long ms = (System.nanoTime() - start) / 1_000_000;
            if (status >= 400) {
                log.warn("Outbound {} {} -> {} ({} ms)", request.getMethod(), target, status, ms);
            } else {
                log.info("Outbound {} {} -> {} ({} ms)", request.getMethod(), target, status, ms);
            }
            return response;
        } catch (IOException | RuntimeException e) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            log.warn("Outbound {} {} failed after {} ms: {}", request.getMethod(), target, ms, e.toString());
            throw e;
        }
    }
}
