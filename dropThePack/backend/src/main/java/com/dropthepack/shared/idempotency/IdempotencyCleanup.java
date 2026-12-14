package com.dropthepack.shared.idempotency;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Stored responses are only needed while a client may still retry; two days is plenty. */
@Component
class IdempotencyCleanup {

    private final JdbcTemplate jdbc;

    IdempotencyCleanup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "0 17 3 * * *")
    @SchedulerLock(name = "idempotency.cleanup")
    void purge() {
        jdbc.update("DELETE FROM idempotency_record WHERE created_at < now() - interval '2 days'");
    }
}
