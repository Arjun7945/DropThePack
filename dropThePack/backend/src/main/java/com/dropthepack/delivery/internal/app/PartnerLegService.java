package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.internal.domain.PackageItem;
import com.dropthepack.delivery.internal.domain.PackageItemRepository;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.partner.JourneyView;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.partner.PartnerSnapshot;
import com.dropthepack.partner.VehicleView;
import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.geo.PolylineCodec;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The partner's side before and after accepting: the feed of open legs, previews, and "my legs". */
@Service
public class PartnerLegService {

    private static final int FEED_LIMIT = 50;
    private static final Set<SegmentStatus> CURRENT = EnumSet.of(SegmentStatus.RESERVED, SegmentStatus.CONFIRMED,
            SegmentStatus.IN_CUSTODY, SegmentStatus.HANDOFF_PENDING);

    private final NamedParameterJdbcTemplate jdbc;
    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final PackageItemRepository items;
    private final PartnerFacade partners;
    private final RouteGeometry geometry;
    private final PricingService pricing;
    private final ViewAssembler views;
    private final DtpProperties props;
    private final RoutesClient routes;
    private final ScheduleService schedule;

    PartnerLegService(NamedParameterJdbcTemplate jdbc, ShipmentRepository shipments, SegmentRepository segments,
                      PackageItemRepository items, PartnerFacade partners, RouteGeometry geometry,
                      PricingService pricing, ViewAssembler views, DtpProperties props,
                      RoutesClient routes, ScheduleService schedule) {
        this.jdbc = jdbc;
        this.shipments = shipments;
        this.segments = segments;
        this.items = items;
        this.partners = partners;
        this.geometry = geometry;
        this.pricing = pricing;
        this.views = views;
        this.props = props;
        this.routes = routes;
        this.schedule = schedule;
    }

    private record Row(UUID segmentId, UUID shipmentId, String publicCode, String tier, boolean urgent,
                       String startLabel, String endLabel, LatLng start, LatLng end, boolean fixedEnd, double startF,
                       double endF, int routeDistanceM, Instant readyAt, long earning, long bonus, Double distHere,
                       Double distJourney) {}

    // ================================================================ feed

    /**
     * Open legs that start near the partner now, or near the route of one of their planned journeys and
     * lead the same way. Replacement legs (urgent) come first, then the nearest.
     */
    @Transactional(readOnly = true)
    public List<Views.FeedItem> feed(UUID partnerId, LatLng here, UUID journeyId) {
        PartnerSnapshot me = partners.requireApproved(partnerId);
        if (here == null && journeyId == null) {
            throw ApiException.badRequest("Send your location or choose a journey");
        }
        if (journeyId != null) {
            partners.journey(journeyId).filter(j -> j.partnerId().equals(partnerId))
                    .orElseThrow(() -> ApiException.notFound("Journey"));
        }
        int maxRadius = Math.max(props.matching().quick().pickupRadiusMeters(),
                Math.max(props.matching().medium().pickupRadiusMeters(), props.matching().normal().pickupRadiusMeters()));
        String sql = """
                SELECT seg.id, seg.shipment_id, s.public_code, s.speed_tier, seg.is_replacement,
                       seg.start_label, seg.end_label,
                       ST_Y(seg.start_point::geometry) AS slat, ST_X(seg.start_point::geometry) AS slng,
                       ST_Y(seg.end_point::geometry) AS elat, ST_X(seg.end_point::geometry) AS elng,
                       seg.fixed_end, seg.start_fraction, seg.end_fraction, s.route_distance_m,
                       seg.planned_start_at, seg.earning_paise, seg.bonus_paise,
                       ST_Distance(seg.start_point, ST_GeogFromText(CAST(:here AS text))) AS dist_here,
                       ST_Distance(seg.start_point, j.route) AS dist_journey
                FROM segment seg
                JOIN shipment s ON s.id = seg.shipment_id
                LEFT JOIN partner_journey j ON j.id = CAST(:journey AS uuid) AND j.partner_id = :pid
                WHERE seg.status = 'OPEN'
                  AND s.status IN ('MATCHING','ACTIVE','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERY_FAILED')
                  AND s.sender_id <> :pid
                  AND (s.initial_custodian_id IS NULL OR s.initial_custodian_id <> :pid)
                  AND NOT EXISTS (SELECT 1 FROM segment o WHERE o.shipment_id = s.id AND o.partner_id = :pid
                                  AND o.status NOT IN ('RELEASED','REPLACED','VOID'))
                  AND (ST_DWithin(seg.start_point, ST_GeogFromText(CAST(:here AS text)), :radius)
                       OR (ST_DWithin(seg.start_point, j.route, :radius)
                           AND ST_LineLocatePoint(s.route::geometry, j.destination::geometry)
                               > seg.start_fraction + CAST(:minProgress AS float8) / GREATEST(s.route_distance_m, 1)))
                ORDER BY seg.is_replacement DESC, LEAST(COALESCE(ST_Distance(seg.start_point, ST_GeogFromText(CAST(:here AS text))), 1e9),
                                                         COALESCE(ST_Distance(seg.start_point, j.route), 1e9))
                LIMIT 200
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("here", here == null ? null : RouteGeometry.wkt(here))
                .addValue("journey", journeyId == null ? null : journeyId.toString())
                .addValue("pid", partnerId)
                .addValue("radius", maxRadius)
                .addValue("minProgress", props.matching().minProgressMeters());
        List<Row> rows = jdbc.query(sql, params, PartnerLegService::row);

        List<UUID> shipmentIds = rows.stream().map(Row::shipmentId).distinct().toList();
        Map<UUID, List<PackageItem>> itemsByShipment = shipmentIds.isEmpty() ? Map.of()
                : items.findByShipmentIdIn(shipmentIds).stream().collect(Collectors.groupingBy(PackageItem::getShipmentId));
        int[] cap = sortedDesc(me.maxLengthMm(), me.maxWidthMm(), me.maxHeightMm());

        return rows.stream()
                .filter(r -> {
                    int radius = props.matching().forTier(r.tier()).pickupRadiusMeters();
                    return (r.distHere() != null && r.distHere() <= radius)
                            || (r.distJourney() != null && r.distJourney() <= radius);
                })
                .map(r -> toItem(r, itemsByShipment.getOrDefault(r.shipmentId(), List.of())))
                .filter(f -> f.totalWeightG() <= me.maxWeightG() && fits(f, cap))
                .limit(FEED_LIMIT)
                .toList();
    }

    // ================================================================ open board

    /** How the open board is ordered. */
    public enum BoardSort { NEWEST, NEAREST, EARNING }

    private static final int BOARD_MAX = 100;

    /**
     * Every package that still needs a partner, platform-wide, with no distance limit. A partner can browse it
     * and pick any parcel they like; packages that fit their vehicle are flagged so the UI can highlight them.
     * The same eligibility rules as accepting apply: never your own parcel, never a parcel you already carry.
     */
    @Transactional(readOnly = true)
    public List<Views.BoardItem> board(UUID partnerId, LatLng here, String tier, BoardSort sort, boolean fitsOnly,
                                       int limit) {
        PartnerSnapshot me = partners.requireApproved(partnerId);
        String sql = """
                SELECT seg.id, seg.shipment_id, s.public_code, s.speed_tier, seg.is_replacement,
                       seg.start_label, seg.end_label,
                       ST_Y(seg.start_point::geometry) AS slat, ST_X(seg.start_point::geometry) AS slng,
                       ST_Y(seg.end_point::geometry) AS elat, ST_X(seg.end_point::geometry) AS elng,
                       seg.fixed_end, seg.start_fraction, seg.end_fraction, s.route_distance_m,
                       seg.planned_start_at, seg.earning_paise, seg.bonus_paise,
                       ST_Distance(seg.start_point, ST_GeogFromText(CAST(:here AS text))) AS dist_here,
                       CAST(NULL AS float8) AS dist_journey,
                       s.pickup_label, s.drop_label, COALESCE(s.published_at, s.created_at) AS posted_at
                FROM segment seg
                JOIN shipment s ON s.id = seg.shipment_id
                WHERE seg.status = 'OPEN'
                  AND s.status IN ('MATCHING','ACTIVE','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERY_FAILED')
                  AND (CAST(:tier AS text) IS NULL OR s.speed_tier = CAST(:tier AS text))
                  AND s.sender_id <> :pid
                  AND (s.initial_custodian_id IS NULL OR s.initial_custodian_id <> :pid)
                  AND NOT EXISTS (SELECT 1 FROM segment o WHERE o.shipment_id = s.id AND o.partner_id = :pid
                                  AND o.status NOT IN ('RELEASED','REPLACED','VOID'))
                ORDER BY seg.is_replacement DESC, COALESCE(s.published_at, s.created_at) DESC
                LIMIT 500
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("here", here == null ? null : RouteGeometry.wkt(here))
                .addValue("tier", tier)
                .addValue("pid", partnerId);
        record BoardRow(Row row, String pickup, String drop, Instant postedAt) {}
        List<BoardRow> rows = jdbc.query(sql, params, (rs, i) -> new BoardRow(row(rs, i), rs.getString("pickup_label"),
                rs.getString("drop_label"), rs.getTimestamp("posted_at").toInstant()));

        List<UUID> shipmentIds = rows.stream().map(r -> r.row().shipmentId()).distinct().toList();
        Map<UUID, List<PackageItem>> itemsByShipment = shipmentIds.isEmpty() ? Map.of()
                : items.findByShipmentIdIn(shipmentIds).stream().collect(Collectors.groupingBy(PackageItem::getShipmentId));
        int[] cap = sortedDesc(me.maxLengthMm(), me.maxWidthMm(), me.maxHeightMm());

        java.util.Comparator<Views.BoardItem> order = switch (sort == null ? BoardSort.NEWEST : sort) {
            case NEAREST -> java.util.Comparator.comparing((Views.BoardItem b) -> b.distanceFromMeM() == null
                    ? Integer.MAX_VALUE : b.distanceFromMeM());
            case EARNING -> java.util.Comparator.comparingLong(
                    (Views.BoardItem b) -> b.leg().estimatedEarningPaise() + b.leg().bonusPaise()).reversed();
            case NEWEST -> java.util.Comparator.comparing(Views.BoardItem::postedAt).reversed();
        };
        return rows.stream()
                .map(r -> {
                    List<PackageItem> list = itemsByShipment.getOrDefault(r.row().shipmentId(), List.of());
                    Views.FeedItem leg = toItem(r.row(), list);
                    boolean fits = leg.totalWeightG() <= me.maxWeightG() && fits(leg, cap);
                    Integer fromMe = r.row().distHere() == null ? null : (int) Math.round(r.row().distHere());
                    return new Views.BoardItem(leg, r.pickup(), r.drop(), r.row().routeDistanceM(), list.size(),
                            r.postedAt(), fits, fromMe, null);
                })
                .filter(b -> !fitsOnly || b.fitsVehicle())
                .sorted(java.util.Comparator.comparing((Views.BoardItem b) -> !b.leg().urgent()).thenComparing(order))
                .limit(Math.clamp(limit, 1, BOARD_MAX))
                .map(b -> {
                    List<Views.Photo> photos = views.shipmentPhotos(b.leg().shipmentId());
                    String cover = photos.isEmpty() ? null : photos.getFirst().url();
                    return new Views.BoardItem(b.leg(), b.pickupLabel(), b.dropLabel(), b.routeDistanceM(),
                            b.itemCount(), b.postedAt(), b.fitsVehicle(), b.distanceFromMeM(), cover);
                })
                .toList();
    }

    /** Details of one open leg, with a suggested drop point when the partner's journey leaves the route early. */
    @Transactional(readOnly = true)
    public Views.LegPreview preview(UUID partnerId, UUID segmentId, UUID journeyId) {
        partners.requireApproved(partnerId);
        Segment seg = segments.findById(segmentId).orElseThrow(() -> ApiException.notFound("Leg"));
        if (seg.getStatus() != SegmentStatus.OPEN) {
            throw new ApiException(com.dropthepack.shared.web.ErrorCode.LEG_TAKEN, "This leg is no longer open");
        }
        Shipment s = shipments.findById(seg.getShipmentId()).orElseThrow(() -> ApiException.notFound("Shipment"));
        Views.FeedItem item = toItem(new Row(seg.getId(), s.getId(), s.getPublicCode(), s.getSpeedTier().name(),
                seg.isReplacement(), seg.getStartLabel(), seg.getEndLabel(), Geo.latLng(seg.getStartPoint()),
                Geo.latLng(seg.getEndPoint()), seg.isFixedEnd(), seg.getStartFraction(), seg.getEndFraction(),
                s.getRouteDistanceM(), seg.getPlannedStartAt(), seg.getEarningPaise(), seg.getBonusPaise(), null, null),
                items.findByShipmentId(s.getId()));
        List<LatLng> path = geometry.slice(s.getId(), seg.getStartFraction(), seg.getEndFraction());
        item = withPolyline(item, path);

        LatLng suggested = Geo.latLng(seg.getEndPoint());
        String suggestedLabel = seg.getEndLabel();
        double fraction = seg.getEndFraction();
        boolean whole = true;
        long estimate = seg.getEarningPaise();
        if (journeyId != null && !seg.isReplacement()) {
            JourneyView j = partners.journey(journeyId).filter(x -> x.partnerId().equals(partnerId))
                    .orElseThrow(() -> ApiException.notFound("Journey"));
            double minProgress = props.matching().minProgressMeters() / (double) Math.max(1, s.getRouteDistanceM());
            double f = geometry.project(s.getId(), j.destination()).fraction();
            if (f > seg.getStartFraction() + minProgress && f < seg.getEndFraction() - minProgress) {
                whole = false;
                fraction = f;
                suggested = geometry.pointAt(s.getId(), f);
                suggestedLabel = j.destinationLabel() == null ? "Near your destination" : "Near " + j.destinationLabel();
                estimate = pricing.legEarning(s, seg.getStartFraction(), f, false, List.of());
            }
        }
        return new Views.LegPreview(item, suggested, suggestedLabel, fraction, whole, estimate,
                views.shipmentPhotos(s.getId()), views.items(s.getId()));
    }

    /** What accepting would mean: the road for this vehicle to this drop point, and when the partner would arrive. */
    public Views.LegEstimate estimate(UUID partnerId, UUID segmentId, UUID vehicleId, UUID journeyId, LatLng drop) {
        partners.requireApproved(partnerId);
        Segment seg = segments.findById(segmentId).orElseThrow(() -> ApiException.notFound("Leg"));
        if (seg.getStatus() != SegmentStatus.OPEN) {
            throw new ApiException(ErrorCode.LEG_TAKEN, "This leg is no longer open");
        }
        Shipment s = shipments.findById(seg.getShipmentId()).orElseThrow(() -> ApiException.notFound("Shipment"));
        VehicleView vehicle = partners.vehicle(vehicleId).filter(v -> v.partnerId().equals(partnerId))
                .orElseThrow(() -> ApiException.notFound("Vehicle"));
        JourneyView journey = journeyId == null ? null : partners.journey(journeyId)
                .filter(j -> j.partnerId().equals(partnerId)).orElseThrow(() -> ApiException.notFound("Journey"));
        RouteResult r = routes.route(Geo.latLng(seg.getStartPoint()), drop != null ? drop : Geo.latLng(seg.getEndPoint()),
                TravelMode.fromVehicle(vehicle.type()));
        Instant start = schedule.earliestStart(seg, journey);
        return new Views.LegEstimate(PolylineCodec.encode(r.path()), r.distanceMeters(), r.duration().toSeconds(), start,
                start.plus(ScheduleService.withSlack(r.duration().toSeconds(), schedule.slack(s))), r.estimated());
    }

    // ================================================================ my legs

    @Transactional(readOnly = true)
    public List<Views.PartnerLeg> myLegs(UUID partnerId, boolean current) {
        List<Segment> mine = current
                ? segments.findByPartnerAndStatuses(partnerId, CURRENT)
                : segments.findRecentByPartner(partnerId).stream().filter(s -> !CURRENT.contains(s.getStatus())).toList();
        return mine.stream()
                .map(seg -> views.partnerLeg(seg, shipments.findById(seg.getShipmentId()).orElseThrow(), partnerId, null))
                .toList();
    }

    @Transactional(readOnly = true)
    public Views.PartnerLeg myLeg(UUID partnerId, UUID segmentId) {
        Segment seg = segments.findById(segmentId)
                .filter(s -> partnerId.equals(s.getPartnerId()))
                .orElseThrow(() -> ApiException.notFound("Leg"));
        Shipment s = shipments.findById(seg.getShipmentId()).orElseThrow();
        List<LatLng> path = seg.getRoutePolyline() != null ? PolylineCodec.decode(seg.getRoutePolyline())
                : geometry.slice(s.getId(), seg.getStartFraction(), seg.getEndFraction());
        return views.partnerLeg(seg, s, partnerId, path);
    }

    // ================================================================ helpers

    private static Row row(ResultSet rs, int i) throws SQLException {
        Timestamp ready = rs.getTimestamp("planned_start_at");
        double distHere = rs.getDouble("dist_here");
        Double here = rs.wasNull() ? null : distHere;
        double distJourney = rs.getDouble("dist_journey");
        Double journey = rs.wasNull() ? null : distJourney;
        return new Row(rs.getObject("id", UUID.class), rs.getObject("shipment_id", UUID.class),
                rs.getString("public_code"), rs.getString("speed_tier"), rs.getBoolean("is_replacement"),
                rs.getString("start_label"), rs.getString("end_label"),
                new LatLng(rs.getDouble("slat"), rs.getDouble("slng")), new LatLng(rs.getDouble("elat"), rs.getDouble("elng")),
                rs.getBoolean("fixed_end"), rs.getDouble("start_fraction"), rs.getDouble("end_fraction"),
                rs.getInt("route_distance_m"), ready == null ? null : ready.toInstant(), rs.getLong("earning_paise"),
                rs.getLong("bonus_paise"), here, journey);
    }

    private static Views.FeedItem toItem(Row r, List<PackageItem> list) {
        int weight = list.stream().mapToInt(PackageItem::totalWeightG).sum();
        int[] max = {0, 0, 0};
        for (PackageItem i : list) {
            int[] d = sortedDesc(i.getLengthMm(), i.getWidthMm(), i.getHeightMm());
            for (int k = 0; k < 3; k++) {
                max[k] = Math.max(max[k], d[k]);
            }
        }
        boolean fragile = list.stream().anyMatch(PackageItem::isFragile);
        List<String> categories = list.stream().map(i -> i.getCategory().name()).distinct().toList();
        Double nearest = r.distHere() != null ? r.distHere() : r.distJourney();
        int legDistance = (int) Math.round((r.endF() - r.startF()) * r.routeDistanceM());
        return new Views.FeedItem(r.segmentId(), r.shipmentId(), r.publicCode(), r.tier(), r.urgent(), r.startLabel(),
                r.endLabel(), r.start(), r.end(), r.fixedEnd(), r.startF(), r.endF(),
                nearest == null ? 0 : (int) Math.round(nearest), legDistance, r.readyAt(), r.earning(), r.bonus(), weight,
                max[0], max[1], max[2], fragile, categories, null);
    }

    private static Views.FeedItem withPolyline(Views.FeedItem f, List<LatLng> path) {
        return new Views.FeedItem(f.segmentId(), f.shipmentId(), f.publicCode(), f.speedTier(), f.urgent(),
                f.startLabel(), f.endLabel(), f.start(), f.end(), f.fixedEnd(), f.startFraction(), f.endFraction(),
                f.distanceToStartM(), f.legDistanceM(), f.readyAt(), f.estimatedEarningPaise(), f.bonusPaise(),
                f.totalWeightG(), f.maxLengthMm(), f.maxWidthMm(), f.maxHeightMm(), f.fragile(), f.categories(),
                PolylineCodec.encode(path));
    }

    private static boolean fits(Views.FeedItem f, int[] cap) {
        return f.maxLengthMm() <= cap[0] && f.maxWidthMm() <= cap[1] && f.maxHeightMm() <= cap[2];
    }

    private static int[] sortedDesc(int a, int b, int c) {
        int[] v = {a, b, c};
        Arrays.sort(v);
        return new int[] {v[2], v[1], v[0]};
    }
}
