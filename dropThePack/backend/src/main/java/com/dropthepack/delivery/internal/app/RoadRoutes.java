package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.partner.VehicleView;
import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.PolylineCodec;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Finds the road for legs that have none yet: accepted while the maps provider was unavailable, accepted before it was
 * switched on, or shortened by an emergency handover. Until then their map shows part of the parcel's overall route.
 */
@Component
class RoadRoutes {

    private static final Logger log = LoggerFactory.getLogger(RoadRoutes.class);
    private static final Set<SegmentStatus> CURRENT = EnumSet.of(SegmentStatus.RESERVED, SegmentStatus.CONFIRMED,
            SegmentStatus.IN_CUSTODY, SegmentStatus.HANDOFF_PENDING);
    private static final int MAX_PER_RUN = 5;

    private final SegmentRepository segments;
    private final PartnerFacade partners;
    private final RoutesClient routes;
    private final JdbcTemplate jdbc;
    /** Legs no road was found for; asked again only after some hours. */
    private final Cache<UUID, Boolean> hopeless = Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(6)).build();

    RoadRoutes(SegmentRepository segments, PartnerFacade partners, RoutesClient routes, JdbcTemplate jdbc) {
        this.segments = segments;
        this.partners = partners;
        this.routes = routes;
        this.jdbc = jdbc;
    }

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT20S")
    @SchedulerLock(name = "delivery.road-routes", lockAtMostFor = "PT5M")
    void findMissing() {
        if (!routes.knowsRoads()) {
            return;
        }
        segments.findWithoutRoad(CURRENT).stream().filter(s -> hopeless.getIfPresent(s.getId()) == null)
                .limit(MAX_PER_RUN).forEach(this::find);
    }

    private void find(Segment s) {
        try {
            TravelMode mode = TravelMode.fromVehicle(
                    partners.vehicle(s.getVehicleId()).map(VehicleView::type).orElse(null));
            RouteResult r = routes.route(Geo.latLng(s.getStartPoint()), Geo.latLng(s.getEndPoint()), mode);
            if (r.estimated()) {
                return;
            }
            // only if nobody changed the leg meanwhile: its end may have moved
            jdbc.update("""
                    UPDATE segment SET route_polyline = ?, distance_m = ?, est_duration_s = ?, version = version + 1
                    WHERE id = ? AND version = ?
                    """, PolylineCodec.encode(r.path()), r.distanceMeters(), (int) r.duration().toSeconds(), s.getId(),
                    s.getVersion());
        } catch (RuntimeException e) {
            hopeless.put(s.getId(), true);
            log.warn("No road found for leg {}: {}", s.getId(), e.getMessage());
        }
    }
}
