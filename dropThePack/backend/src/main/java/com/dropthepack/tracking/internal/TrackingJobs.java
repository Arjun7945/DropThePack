package com.dropthepack.tracking.internal;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.partner.LastLocation;
import com.dropthepack.partner.PartnerFacade;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Late detection for partners whose phones went quiet, live status pushes, and ping retention.
 */
@Component
class TrackingJobs {

    private static final Logger log = LoggerFactory.getLogger(TrackingJobs.class);
    private static final Duration QUIET = Duration.ofMinutes(5);
    private static final Duration QUIET_ETA_STEP = Duration.ofMinutes(10);

    private final DeliveryFacade delivery;
    private final PartnerFacade partners;
    private final LiveBroadcaster live;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    TrackingJobs(DeliveryFacade delivery, PartnerFacade partners, LiveBroadcaster live, JdbcTemplate jdbc, Clock clock) {
        this.delivery = delivery;
        this.partners = partners;
        this.live = live;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** A partner holding a parcel past its due time without fresh pings is reported late. */
    @Scheduled(fixedDelayString = "PT2M", initialDelayString = "PT1M")
    @SchedulerLock(name = "tracking.late", lockAtMostFor = "PT5M")
    void detectLate() {
        Instant now = clock.instant();
        for (DeliveryFacade.ActiveLeg leg : delivery.activeLegs()) {
            if (!"IN_CUSTODY".equals(leg.status()) || leg.due() == null || leg.due().isAfter(now)) {
                continue;
            }
            LastLocation last = partners.lastLocation(leg.partnerId()).orElse(null);
            boolean quiet = last == null || last.updatedAt() == null || last.updatedAt().isBefore(now.minus(QUIET));
            Instant eta = quiet || last.point() == null ? now.plus(QUIET_ETA_STEP)
                    : TrackingService.eta(leg, last.point(), last.speedMps(), now);
            try {
                delivery.reportEta(leg.segmentId(), eta);
            } catch (RuntimeException e) {
                log.warn("Late check for leg {} failed: {}", leg.segmentId(), e.getMessage());
            }
        }
    }

    @Scheduled(cron = "0 23 4 * * *")
    @SchedulerLock(name = "tracking.prune")
    void prunePings() {
        int n = jdbc.update("DELETE FROM location_ping WHERE recorded_at < now() - interval '30 days'");
        log.info("Pruned {} old location pings", n);
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.ShipmentStatusChanged e) {
        live.status(e.shipmentId(), e.status());
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.PartnerLate e) {
        live.event(e.shipmentId(), "LATE", Map.of("delayMinutes", e.delayMinutes(), "eta", e.newEta().toString()));
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.HandoverCompleted e) {
        live.event(e.shipmentId(), "HANDOVER", Map.of("handoverId", e.handoverId().toString(), "type", e.type()));
    }
}
