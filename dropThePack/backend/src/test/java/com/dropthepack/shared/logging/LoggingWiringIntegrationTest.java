package com.dropthepack.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.dropthepack.AbstractIntegrationTest;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.transaction.support.TransactionTemplate;

/** Proves the logging context reaches async event listeners and that every scheduled job gets a readable name. */
class LoggingWiringIntegrationTest extends AbstractIntegrationTest {

    record Ping(String value) {}

    /** Spring proxies this bean (async + transactional listener), so state is read through a method, not a field. */
    static class PingListener {
        private final CompletableFuture<List<String>> seen = new CompletableFuture<>();

        @ApplicationModuleListener
        void on(Ping ping) {
            seen.complete(List.of(Thread.currentThread().getName(), String.valueOf(MDC.get(RequestIds.MDC_REQUEST_ID))));
        }

        CompletableFuture<List<String>> seen() {
            return seen;
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        PingListener pingListener() {
            return new PingListener();
        }
    }

    @Autowired ApplicationEventPublisher events;
    @Autowired TransactionTemplate tx;
    @Autowired PingListener listener;
    @Autowired List<ScheduledTaskHolder> scheduled;

    @Test
    void listenersRunOnTheEventExecutorWithTheCallersRequestId() throws Exception {
        MDC.put(RequestIds.MDC_REQUEST_ID, "req-async-00000001");
        try {
            tx.executeWithoutResult(status -> events.publishEvent(new Ping("x")));
        } finally {
            MDC.clear();
        }
        List<String> seen = listener.seen().get(10, TimeUnit.SECONDS);
        assertThat(seen.get(0)).startsWith("event-");
        assertThat(seen.get(1)).isEqualTo("req-async-00000001");
    }

    @Test
    void everyScheduledJobHasAReadableName() {
        List<String> names = scheduled.stream()
                .flatMap(h -> h.getScheduledTasks().stream())
                .map(t -> JobLoggingTaskScheduler.jobName(t.getTask().getRunnable()))
                .toList();
        List<String> unnamed = scheduled.stream()
                .flatMap(h -> h.getScheduledTasks().stream())
                .filter(t -> "scheduled-task".equals(JobLoggingTaskScheduler.jobName(t.getTask().getRunnable())))
                .map(t -> t.getClass().getName() + " / " + t.getTask().getClass().getName() + " / "
                        + t.getTask().getRunnable().getClass().getName() + " / " + t.getTask().getRunnable())
                .toList();
        assertThat(unnamed).as("unnamed tasks").isEmpty();
        assertThat(names).isNotEmpty();
        assertThat(names).contains("DeliveryJobs.expireStale", "EventOutboxJobs.retryFailed", "TrackingJobs.detectLate",
                "PaymentListeners.settleEscrow", "Moments");
    }
}
