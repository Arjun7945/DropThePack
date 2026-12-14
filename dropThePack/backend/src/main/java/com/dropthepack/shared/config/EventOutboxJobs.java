package com.dropthepack.shared.config;

import java.time.Duration;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the event outbox healthy: a listener that failed (for example a refund while the payment
 * provider was down) is retried, and finished publications are pruned.
 */
@Component
class EventOutboxJobs {

    private static final Logger log = LoggerFactory.getLogger(EventOutboxJobs.class);

    private final IncompleteEventPublications incomplete;
    private final CompletedEventPublications completed;

    EventOutboxJobs(IncompleteEventPublications incomplete, CompletedEventPublications completed) {
        this.incomplete = incomplete;
        this.completed = completed;
    }

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT5M")
    @SchedulerLock(name = "events.retry", lockAtMostFor = "PT9M")
    void retryFailed() {
        try {
            incomplete.resubmitIncompletePublicationsOlderThan(Duration.ofMinutes(15));
        } catch (RuntimeException e) {
            log.warn("Retrying failed events: {}", e.getMessage());
        }
    }

    @Scheduled(cron = "0 41 3 * * *")
    @SchedulerLock(name = "events.prune")
    void prune() {
        completed.deletePublicationsOlderThan(Duration.ofDays(7));
    }
}
