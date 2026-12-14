package com.dropthepack.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.dropthepack.shared.web.ErrorCode;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.scheduling.support.ScheduledMethodRunnable;

class LoggingUnitTest {

    @Test
    void masksTokenSegmentsAndDropsQueryStrings() {
        assertThat(LogSanitizer.path("/api/v1/media/local/abc.def123?x=1")).isEqualTo("/api/v1/media/local/***");
        assertThat(LogSanitizer.path("/api/v1/track/tok123/rating")).isEqualTo("/api/v1/track/***/rating");
        assertThat(LogSanitizer.path("/api/v1/shipments/42?key=secret")).isEqualTo("/api/v1/shipments/42");
        assertThat(LogSanitizer.path(null)).isEqualTo("/");
    }

    @Test
    void flattensAndCapsBrowserText() {
        assertThat(LogSanitizer.text("line1\nline2\r\nFAKE LOG LINE", 100)).isEqualTo("line1 line2  FAKE LOG LINE");
        assertThat(LogSanitizer.text("x".repeat(50), 10)).isEqualTo("xxxxxxxxxx…");
    }

    @Test
    void acceptsOnlyWellFormedRequestIds() {
        String good = "3f2b1c9e-1a2b-4c3d-9e8f-001122334455";
        assertThat(RequestIds.acceptOrCreate(good)).isEqualTo(good);
        assertThat(RequestIds.acceptOrCreate("bad\nid")).isNotEqualTo("bad\nid").matches("[0-9a-f-]{36}");
        assertThat(RequestIds.acceptOrCreate("\"},{\"x\":1")).doesNotContain("\"");
        assertThat(RequestIds.acceptOrCreate(null)).isNotBlank();
        assertThat(RequestIds.isValid("short")).isFalse();
    }

    static class SampleJobs {
        void expireStale() {}
    }

    @Test
    void namesScheduledJobsByClassAndMethod() throws Exception {
        Method m = SampleJobs.class.getDeclaredMethod("expireStale");
        Runnable task = new ScheduledMethodRunnable(new SampleJobs(), m);
        assertThat(JobLoggingTaskScheduler.jobName(task)).isEqualTo("LoggingUnitTest$SampleJobs.expireStale");
        Runnable wrapped = new Runnable() {
            @Override public void run() {}
            @Override public String toString() { return "Wrapper for " + task; }
        };
        assertThat(JobLoggingTaskScheduler.jobName(wrapped)).isEqualTo("LoggingUnitTest$SampleJobs.expireStale");
    }

    @Test
    void filterKeepsTheCallersIdEchoesItAndClearsTheMdc() throws Exception {
        String id = "11111111-2222-3333-4444-555555555555";
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/shipments");
        req.addHeader(RequestIds.HEADER, id);
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<String> seenInside = new AtomicReference<>();
        MockFilterChain chain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
                seenInside.set(MDC.get(RequestIds.MDC_REQUEST_ID));
                request.setAttribute(RequestIds.ATTR_ERROR_CODE, ErrorCode.KYC_REQUIRED.name());
                ((MockHttpServletResponse) response).setStatus(403);
            }
        };

        new RequestLoggingFilter().doFilter(req, res, chain);

        assertThat(seenInside.get()).isEqualTo(id);
        assertThat(res.getHeader(RequestIds.HEADER)).isEqualTo(id);
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    void decoratorCarriesTheMdcIntoAnotherThread() throws Exception {
        MDC.put(RequestIds.MDC_REQUEST_ID, "req-12345678");
        AtomicReference<String> seen = new AtomicReference<>();
        Runnable task = new MdcTaskDecorator().decorate(() -> seen.set(MDC.get(RequestIds.MDC_REQUEST_ID)));
        MDC.clear();
        Thread t = new Thread(task);
        t.start();
        t.join();
        assertThat(seen.get()).isEqualTo("req-12345678");
    }
}
