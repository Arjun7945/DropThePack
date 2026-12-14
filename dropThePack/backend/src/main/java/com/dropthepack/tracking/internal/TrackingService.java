package com.dropthepack.tracking.internal;

import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.RateLimiter;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Location pings from the partner app. The latest point updates the partner's last location; while a
 * partner carries or is heading to a parcel, pings are also stored, broadcast to the shipment, and
 * turned into an ETA so a late partner is noticed early.
 */
@Service
class TrackingService {

    /** Used when the phone reports no usable speed (about 30 km/h). */
    static final double DEFAULT_SPEED_MPS = 8.3;
    private static final double ROAD_FACTOR = 1.3;
    /** Further than this from the planned road, the partner is taking another one. */
    private static final double MAX_OFF_ROAD_M = 3_000;
    private static final Duration MAX_PING_AGE = Duration.ofHours(1);
    private static final int MAX_BATCH = 60;

    private final JdbcTemplate jdbc;
    private final PartnerFacade partners;
    private final DeliveryFacade delivery;
    private final LiveBroadcaster live;
    private final RateLimiter rateLimiter;
    private final Clock clock;
    private final Cache<UUID, Instant> etaThrottle = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(5)).maximumSize(100_000).build();

    TrackingService(JdbcTemplate jdbc, PartnerFacade partners, DeliveryFacade delivery, LiveBroadcaster live,
                    RateLimiter rateLimiter, Clock clock) {
        this.jdbc = jdbc;
        this.partners = partners;
        this.delivery = delivery;
        this.live = live;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    record Ping(LatLng point, Float accuracyM, Float speedMps, Integer headingDeg, Instant recordedAt) {}

    record IngestResult(int accepted, int activeLegs) {}

    @Transactional
    public IngestResult ingest(UUID partnerId, List<Ping> pings) {
        rateLimiter.check("location-ping", partnerId.toString(), 30, Duration.ofMinutes(1));
        if (pings.size() > MAX_BATCH) {
            throw ApiException.badRequest("Send at most " + MAX_BATCH + " points at a time");
        }
        if (partners.find(partnerId).isEmpty()) {
            throw ApiException.forbidden("Only delivery partners share their location");
        }
        Instant now = clock.instant();
        List<Ping> valid = pings.stream()
                .filter(p -> p.recordedAt() != null && p.recordedAt().isAfter(now.minus(MAX_PING_AGE))
                        && !p.recordedAt().isAfter(now.plusSeconds(60)))
                .sorted(Comparator.comparing(Ping::recordedAt))
                .toList();
        if (valid.isEmpty()) {
            return new IngestResult(0, 0);
        }
        Ping latest = valid.getLast();
        partners.updateLastLocation(partnerId, latest.point(), latest.headingDeg(), latest.speedMps(), latest.recordedAt());

        List<DeliveryFacade.ActiveLeg> legs = delivery.activeLegsOf(partnerId);
        if (legs.isEmpty()) {
            return new IngestResult(valid.size(), 0);
        }
        jdbc.batchUpdate("""
                INSERT INTO location_ping (partner_id, point, accuracy_m, speed_mps, heading_deg, recorded_at)
                VALUES (?, ST_GeogFromText(?), ?, ?, ?, ?)
                """, valid, valid.size(), (ps, p) -> {
            ps.setObject(1, partnerId);
            ps.setString(2, "POINT(" + p.point().lng() + " " + p.point().lat() + ")");
            ps.setObject(3, p.accuracyM());
            ps.setObject(4, p.speedMps());
            ps.setObject(5, p.headingDeg() == null ? null : p.headingDeg().shortValue());
            ps.setTimestamp(6, Timestamp.from(p.recordedAt()));
        });
        for (DeliveryFacade.ActiveLeg leg : legs) {
            live.location(leg.shipmentId(), partnerId, latest.point().lat(), latest.point().lng(), latest.headingDeg(),
                    latest.recordedAt(), !"CONFIRMED".equals(leg.status()));
            if (!"CONFIRMED".equals(leg.status())) {
                maybeReportEta(leg, latest, now);
            }
        }
        return new IngestResult(valid.size(), legs.size());
    }

    /** One partner of a running shipment; {@code carrying} is true for the one who holds the parcel. */
    record LivePosition(UUID partnerId, double lat, double lng, Integer heading, Instant at, boolean carrying) {}

    @Transactional(readOnly = true)
    public List<LivePosition> positions(UUID shipmentId) {
        Instant oldest = clock.instant().minus(MAX_PING_AGE);
        return delivery.activeLegsOfShipment(shipmentId).stream()
                .flatMap(leg -> partners.lastLocation(leg.partnerId()).stream()
                        .filter(l -> l.point() != null && l.updatedAt().isAfter(oldest))
                        .map(l -> new LivePosition(leg.partnerId(), l.point().lat(), l.point().lng(), l.headingDeg(),
                                l.updatedAt(), !"CONFIRMED".equals(leg.status()))))
                .toList();
    }

    /** At most once a minute per leg, so a chatty phone does not reshuffle the schedule constantly. */
    private void maybeReportEta(DeliveryFacade.ActiveLeg leg, Ping at, Instant now) {
        Instant last = etaThrottle.getIfPresent(leg.segmentId());
        if (last != null && last.isAfter(now.minusSeconds(60))) {
            return;
        }
        etaThrottle.put(leg.segmentId(), now);
        delivery.reportEta(leg.segmentId(), eta(leg, at.point(), at.speedMps(), now));
    }

    /** The rest of the leg's road at the pace planned for it (traffic included), plus the way back to it. */
    static Instant eta(DeliveryFacade.ActiveLeg leg, LatLng at, Float speedMps, Instant now) {
        if (leg.road().size() > 1 && leg.roadSeconds() > 0) {
            Geo.Progress p = Geo.progress(leg.road(), at);
            if (p.offPathMeters() < MAX_OFF_ROAD_M) {
                return now.plusSeconds(Math.round(p.remainingFraction() * leg.roadSeconds()
                        + p.offPathMeters() * ROAD_FACTOR / DEFAULT_SPEED_MPS));
            }
        }
        return eta(at, leg.target(), speedMps, now);
    }

    static Instant eta(LatLng from, LatLng to, Float speedMps, Instant now) {
        double speed = speedMps != null && speedMps > 1.5f ? Math.min(speedMps, 25f) : DEFAULT_SPEED_MPS;
        double seconds = Geo.distanceMeters(from, to) * ROAD_FACTOR / speed;
        return now.plusSeconds(Math.round(seconds));
    }
}
