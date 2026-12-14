package com.dropthepack.shared.logging;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;

/**
 * Wraps the scheduler that runs {@code @Scheduled} jobs. Each run gets its own request id and a {@code job} name in
 * the MDC (so the work it does, and the events it publishes, can be followed), and logs its duration: DEBUG
 * normally, INFO when slow, WARN when it fails.
 */
public class JobLoggingTaskScheduler implements TaskScheduler {

    private static final Logger log = LoggerFactory.getLogger("job");
    private static final Duration SLOW = Duration.ofSeconds(5);
    /** {@code com.example.SomeJobs.method}, possibly inside a wrapper's toString and with a proxy suffix. */
    private static final Pattern METHOD = Pattern.compile("([A-Za-z0-9_$]+)(?:\\$\\$[A-Za-z0-9_$]+)?\\.([A-Za-z0-9_]+)\\s*$");
    /** A lambda task ({@code org.x.Moments$Task$$Lambda/0x…@1a2b}): named after its top-level class, {@code Moments}. */
    private static final Pattern LAMBDA = Pattern.compile("\\.([A-Za-z0-9_]+)(?:\\$[A-Za-z0-9_]+)*\\$\\$Lambda");

    private final TaskScheduler delegate;

    public JobLoggingTaskScheduler(TaskScheduler delegate) {
        this.delegate = delegate;
    }

    @Override
    public Clock getClock() {
        return delegate.getClock();
    }

    @Override
    public ScheduledFuture<?> schedule(Runnable task, Trigger trigger) {
        return delegate.schedule(wrap(task), trigger);
    }

    @Override
    public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
        return delegate.schedule(wrap(task), startTime);
    }

    @Override
    public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Instant startTime, Duration period) {
        return delegate.scheduleAtFixedRate(wrap(task), startTime, period);
    }

    @Override
    public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Duration period) {
        return delegate.scheduleAtFixedRate(wrap(task), period);
    }

    @Override
    public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Instant startTime, Duration delay) {
        return delegate.scheduleWithFixedDelay(wrap(task), startTime, delay);
    }

    @Override
    public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Duration delay) {
        return delegate.scheduleWithFixedDelay(wrap(task), delay);
    }

    static String jobName(Runnable task) {
        String text = String.valueOf(task);
        Matcher m = METHOD.matcher(text);
        if (m.find()) {
            return m.group(1) + "." + m.group(2);
        }
        Matcher lambda = LAMBDA.matcher(text);
        return lambda.find() ? lambda.group(1) : "scheduled-task";
    }

    private Runnable wrap(Runnable task) {
        String job = jobName(task);
        return () -> {
            MDC.put(RequestIds.MDC_REQUEST_ID, RequestIds.create());
            MDC.put(RequestIds.MDC_JOB, job);
            long start = System.nanoTime();
            try {
                task.run();
                long ms = (System.nanoTime() - start) / 1_000_000;
                MDC.put("durationMs", Long.toString(ms));
                if (ms >= SLOW.toMillis()) {
                    log.info("Job {} finished slowly ({} ms)", job, ms);
                } else {
                    log.debug("Job {} finished ({} ms)", job, ms);
                }
            } catch (RuntimeException | Error e) {
                MDC.put("durationMs", Long.toString((System.nanoTime() - start) / 1_000_000));
                log.warn("Job {} failed: {}", job, e.toString());
                throw e;
            } finally {
                MDC.clear();
            }
        };
    }
}
