package com.dropthepack.partner.internal;

import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.identity.KycVerified;
import com.dropthepack.identity.UserSummary;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.partner.JourneyCandidate;
import com.dropthepack.partner.JourneyView;
import com.dropthepack.partner.LastLocation;
import com.dropthepack.partner.PartnerApproved;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.partner.PartnerProfileCard;
import com.dropthepack.partner.PartnerSnapshot;
import com.dropthepack.partner.PartnerWentOffDuty;
import com.dropthepack.partner.VehicleView;
import com.dropthepack.routing.RouteResult;
import com.dropthepack.routing.RoutesClient;
import com.dropthepack.routing.TravelMode;
import com.dropthepack.shared.audit.AdminAudit;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.security.Roles;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PartnerService implements PartnerFacade {

    private static final Set<String> PLATE_REQUIRED = Set.of("MOTORBIKE", "SCOOTER", "CAR", "VAN");

    private final PartnerProfileRepository profiles;
    private final VehicleRepository vehicles;
    private final PartnerJourneyRepository journeys;
    private final PartnerLastLocationRepository locations;
    private final IdentityFacade identity;
    private final MediaFacade media;
    private final RoutesClient routes;
    private final NamedParameterJdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final AdminAudit audit;
    private final DtpProperties props;
    private final Clock clock;

    PartnerService(PartnerProfileRepository profiles, VehicleRepository vehicles, PartnerJourneyRepository journeys,
                   PartnerLastLocationRepository locations, IdentityFacade identity, MediaFacade media,
                   RoutesClient routes, NamedParameterJdbcTemplate jdbc, ApplicationEventPublisher events,
                   AdminAudit audit, DtpProperties props, Clock clock) {
        this.profiles = profiles;
        this.vehicles = vehicles;
        this.journeys = journeys;
        this.locations = locations;
        this.identity = identity;
        this.media = media;
        this.routes = routes;
        this.jdbc = jdbc;
        this.events = events;
        this.audit = audit;
        this.props = props;
        this.clock = clock;
    }

    // ================================================================ onboarding

    @Transactional
    PartnerSnapshot apply(UUID userId, PartnerProfile.Mode mode, int maxWeightG, int maxLengthMm, int maxWidthMm,
                          int maxHeightMm, int maxParcels, String handlingLimits) {
        // Order of onboarding: identity first, then capacity, then a vehicle, then parcels.
        if (!identity.get(userId).kycVerified()) {
            throw new ApiException(ErrorCode.KYC_REQUIRED, "Verify your identity before you register as a delivery partner");
        }
        PartnerProfile p = profiles.findById(userId).orElseGet(() -> new PartnerProfile(userId));
        p.setCapacity(mode, maxWeightG, maxLengthMm, maxWidthMm, maxHeightMm, maxParcels, handlingLimits);
        // save() merges a new entity with an assigned id and returns the managed copy; keep working on that one
        p = profiles.save(p);
        tryAutoApprove(p);
        return snapshot(p);
    }

    @ApplicationModuleListener
    public void on(KycVerified event) {
        profiles.findById(event.userId()).ifPresent(this::tryAutoApprove);
    }

    private void tryAutoApprove(PartnerProfile p) {
        if (p.getApprovalStatus() != PartnerProfile.ApprovalStatus.PENDING || !props.rules().partnerAutoApprove()) {
            return;
        }
        if (identity.get(p.getUserId()).kycVerified()) {
            approve(p);
        }
    }

    private void approve(PartnerProfile p) {
        p.approve(clock.instant());
        identity.grantRole(p.getUserId(), Roles.PARTNER);
        events.publishEvent(new PartnerApproved(p.getUserId()));
    }

    @Transactional
    void adminDecide(UUID adminId, UUID partnerId, String action, String note) {
        PartnerProfile p = profile(partnerId);
        switch (action) {
            case "APPROVE" -> {
                if (!identity.get(partnerId).kycVerified()) {
                    throw new ApiException(ErrorCode.KYC_REQUIRED, "The partner's identity is not verified yet");
                }
                approve(p);
            }
            case "SUSPEND" -> {
                p.setApprovalStatus(PartnerProfile.ApprovalStatus.SUSPENDED);
                identity.revokeRole(partnerId, Roles.PARTNER);
            }
            case "REJECT" -> {
                p.setApprovalStatus(PartnerProfile.ApprovalStatus.REJECTED);
                identity.revokeRole(partnerId, Roles.PARTNER);
            }
            default -> throw ApiException.badRequest("Unknown action " + action);
        }
        audit.record(adminId, "PARTNER_" + action, "PARTNER", partnerId, note);
    }

    @Transactional
    void verifyVehicle(UUID adminId, UUID vehicleId) {
        Vehicle v = vehicles.findById(vehicleId).orElseThrow(() -> ApiException.notFound("Vehicle"));
        v.markVerified();
        audit.record(adminId, "VEHICLE_VERIFY", "VEHICLE", vehicleId, v.getRegNumber());
    }

    @Transactional(readOnly = true)
    List<PartnerAdminRow> listByStatus(PartnerProfile.ApprovalStatus status) {
        return profiles.findByApprovalStatusOrderByCreatedAtAsc(status).stream().map(p -> {
            UserSummary u = identity.get(p.getUserId());
            return new PartnerAdminRow(p.getUserId(), u.fullName(), u.kycStatus(), p.getApprovalStatus().name(),
                    p.getDefaultMode().name(), vehicleViews(p.getUserId()));
        }).toList();
    }

    @Transactional(readOnly = true)
    PartnerMe me(UUID userId) {
        PartnerProfile p = profiles.findById(userId).orElse(null);
        UserSummary u = identity.get(userId);
        return new PartnerMe(p == null ? null : snapshot(p), u.kycStatus(), p == null ? null : p.getHandlingLimits(),
                vehicleViews(userId), lastLocation(userId).orElse(null));
    }

    // ================================================================ vehicles

    @Transactional
    VehicleView addVehicle(UUID partnerId, String type, String name, String reg, String color) {
        profile(partnerId);
        Vehicle v = new Vehicle(partnerId, type, name, reg, color);
        checkRegistration(v, partnerId, null);
        return view(vehicles.save(v));
    }

    /** Motor vehicles need a number plate, and a plate belongs to one active vehicle on the platform. */
    private void checkRegistration(Vehicle v, UUID partnerId, UUID vehicleId) {
        if (v.getRegNumber() == null) {
            if (PLATE_REQUIRED.contains(v.getType())) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED, "Add the registration number of your vehicle",
                        Map.of("regNumber", "is required for this vehicle"));
            }
            return;
        }
        vehicles.findByRegNumberAndActiveTrue(v.getRegNumber()).filter(x -> !x.getId().equals(vehicleId)).ifPresent(x -> {
            throw new ApiException(ErrorCode.CONFLICT, x.getPartnerId().equals(partnerId)
                    ? v.getRegNumber() + " is already in your garage"
                    : v.getRegNumber() + " is already registered by another partner. Check the number, or remove it from "
                            + "the other account first.");
        });
    }

    @Transactional
    VehicleView updateVehicle(UUID partnerId, UUID vehicleId, String type, String name, String reg, String color) {
        Vehicle v = ownVehicle(partnerId, vehicleId);
        checkRegistration(new Vehicle(partnerId, type, name, reg, color), partnerId, vehicleId);
        v.update(type, name, reg, color);
        return view(v);
    }

    @Transactional
    void removeVehicle(UUID partnerId, UUID vehicleId) {
        ownVehicle(partnerId, vehicleId).deactivate();
    }

    List<VehicleView> vehicleViews(UUID partnerId) {
        return vehicles.findByPartnerIdAndActiveTrueOrderByCreatedAtAsc(partnerId).stream().map(PartnerService::view).toList();
    }

    // ================================================================ journeys

    @Transactional
    JourneyView planJourney(UUID partnerId, UUID vehicleId, LatLng origin, LatLng destination, String originLabel,
                            String destLabel, Instant departureAt, String modeOverride) {
        PartnerProfile p = profile(partnerId);
        String mode;
        if (vehicleId != null) {
            mode = ownVehicle(partnerId, vehicleId).getType();
        } else {
            mode = modeOverride != null ? modeOverride : p.getDefaultMode().name();
        }
        if (departureAt.isBefore(clock.instant().minusSeconds(15 * 60))) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Departure time is in the past");
        }
        RouteResult r = routes.route(origin, destination, TravelMode.fromVehicle(mode));
        PartnerJourney j = journeys.save(new PartnerJourney(partnerId, vehicleId, mode, Geo.point(origin),
                Geo.point(destination), Geo.line(r.path()), originLabel, destLabel, departureAt,
                departureAt.plus(r.duration())));
        return view(j);
    }

    @Transactional
    JourneyView changeJourney(UUID partnerId, UUID journeyId, PartnerJourney.Status status) {
        PartnerJourney j = journeys.findById(journeyId).filter(x -> x.getPartnerId().equals(partnerId))
                .orElseThrow(() -> ApiException.notFound("Journey"));
        j.setStatus(status);
        return view(j);
    }

    @Transactional(readOnly = true)
    List<JourneyView> myJourneys(UUID partnerId) {
        return journeys.findTop50ByPartnerIdOrderByDepartureAtDesc(partnerId).stream().map(PartnerService::view).toList();
    }

    // ================================================================ availability

    /**
     * Going on duty needs a place to look for parcels around: the partner's live position, or one they chose
     * ({@code placeLabel} set). Going off duty always works.
     */
    @Transactional
    LastLocation setAvailability(UUID partnerId, boolean available, LatLng point, String placeLabel) {
        PartnerLastLocation l = locations.findById(partnerId).orElseGet(() -> new PartnerLastLocation(partnerId));
        if (!available) {
            l.endDuty();
            return view(locations.save(l));
        }
        requireApproved(partnerId);
        if (vehicleViews(partnerId).isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Add a vehicle to your garage before you go on duty");
        }
        if (point == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Share your location or choose a place to go on duty");
        }
        Instant now = clock.instant();
        boolean chosen = placeLabel != null && !placeLabel.isBlank();
        if (!chosen) {
            l.update(Geo.point(point), null, null, now);
        }
        l.startDuty(chosen ? Geo.point(point) : null, chosen ? placeLabel.strip() : null, now);
        return view(locations.save(l));
    }

    /** The app says the partner is still around, with their position when it has one. Never switches duty on. */
    @Transactional
    LastLocation stillOnDuty(UUID partnerId, LatLng point) {
        PartnerLastLocation l = locations.findById(partnerId).orElseGet(() -> new PartnerLastLocation(partnerId));
        if (l.isAvailable()) {
            Instant now = clock.instant();
            if (point != null) {
                l.update(Geo.point(point), null, null, now);
            }
            l.seen(now);
            locations.save(l);
        }
        return view(l);
    }

    @Transactional
    void endIdleDuty() {
        for (PartnerLastLocation l : locations.findIdleOnDuty(clock.instant().minus(props.matching().dutyIdleTimeout()))) {
            l.endDuty();
            events.publishEvent(new PartnerWentOffDuty(l.getPartnerId()));
        }
    }

    // ================================================================ facade

    @Override
    @Transactional(readOnly = true)
    public Optional<PartnerSnapshot> find(UUID partnerId) {
        return profiles.findById(partnerId).map(PartnerService::snapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public PartnerSnapshot requireApproved(UUID partnerId) {
        PartnerSnapshot s = find(partnerId).orElseThrow(() ->
                new ApiException(ErrorCode.PARTNER_NOT_APPROVED, "Register as a delivery partner first"));
        if (!s.approved()) {
            throw new ApiException(ErrorCode.PARTNER_NOT_APPROVED, "Your partner account is not approved yet");
        }
        return s;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VehicleView> vehicle(UUID vehicleId) {
        return vehicleId == null ? Optional.empty() : vehicles.findById(vehicleId).map(PartnerService::view);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<JourneyView> journey(UUID journeyId) {
        return journeyId == null ? Optional.empty() : journeys.findById(journeyId).map(PartnerService::view);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LastLocation> lastLocation(UUID partnerId) {
        return locations.findById(partnerId).map(PartnerService::view);
    }

    @Override
    @Transactional(readOnly = true)
    public PartnerProfileCard profileCard(UUID partnerId, UUID vehicleId) {
        PartnerProfile p = profile(partnerId);
        UserSummary u = identity.get(partnerId);
        VehicleView v = vehicleId != null ? vehicle(vehicleId).orElse(null)
                : vehicleViews(partnerId).stream().findFirst().orElse(null);
        String photo = u.photoMediaId() == null ? null : media.downloadUrl(u.photoMediaId());
        return new PartnerProfileCard(partnerId, u.fullName(), photo, u.kycVerified(), p.getRatingAvg(), p.getRatingCount(),
                p.getReliabilityPoints(), p.getCompletedLegs(), p.getCancellationCount(),
                v != null ? v.type() : p.getDefaultMode().name(), v);
    }

    @Override
    @Transactional
    public void updateLastLocation(UUID partnerId, LatLng point, Integer headingDeg, Float speedMps, Instant recordedAt) {
        PartnerLastLocation l = locations.findById(partnerId).orElseGet(() -> new PartnerLastLocation(partnerId));
        l.update(Geo.point(point), headingDeg, speedMps, recordedAt);
        l.seen(clock.instant());
        locations.save(l);
    }

    @Override
    @Transactional(readOnly = true)
    public List<JourneyCandidate> journeysAlongCorridor(LatLng pickup, List<LatLng> shipmentRoute, double startFraction,
                                                        double minProgressFraction, LatLng shipmentDrop, int pickupRadiusM,
                                                        Instant windowStart, Instant windowEnd, int totalWeightG,
                                                        int maxHeightMm) {
        String sql = """
                SELECT j.partner_id, j.id
                FROM partner_journey j
                JOIN partner_profile pp ON pp.user_id = j.partner_id AND pp.approval_status = 'APPROVED'
                WHERE j.status IN ('PLANNED','IN_PROGRESS')
                  AND j.departure_at BETWEEN :ws AND :we
                  AND ST_DWithin(j.route, ST_GeogFromText(:pickup), :radius)
                  AND ST_LineLocatePoint(ST_GeomFromText(:route, 4326), j.destination::geometry) > :minFrac
                  AND ST_LineLocatePoint(j.route::geometry, ST_GeomFromText(:pickup, 4326))
                      < ST_LineLocatePoint(j.route::geometry, ST_ClosestPoint(j.route::geometry, ST_GeomFromText(:drop, 4326)))
                  AND pp.max_weight_g >= :weight
                  AND pp.max_height_mm >= :height
                LIMIT 500
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("ws", Timestamp.from(windowStart))
                .addValue("we", Timestamp.from(windowEnd))
                .addValue("pickup", wktPoint(pickup))
                .addValue("drop", wktPoint(shipmentDrop))
                .addValue("route", wktLine(shipmentRoute))
                .addValue("radius", pickupRadiusM)
                .addValue("minFrac", startFraction + minProgressFraction)
                .addValue("weight", totalWeightG)
                .addValue("height", maxHeightMm);
        return jdbc.query(sql, params, (rs, i) -> new JourneyCandidate(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> availablePartnersNear(LatLng point, int radiusM, int totalWeightG, int maxHeightMm) {
        String sql = """
                SELECT l.partner_id
                FROM partner_last_location l
                JOIN partner_profile pp ON pp.user_id = l.partner_id AND pp.approval_status = 'APPROVED'
                WHERE l.available
                  AND l.duty_seen_at > :seenAfter
                  AND (ST_DWithin(l.duty_point, ST_GeogFromText(:p), :radius)
                       OR (l.duty_point IS NULL AND ST_DWithin(l.point, ST_GeogFromText(:p), :radius)))
                  AND pp.max_weight_g >= :weight
                  AND pp.max_height_mm >= :height
                  AND EXISTS (SELECT 1 FROM vehicle v WHERE v.partner_id = l.partner_id AND v.active)
                LIMIT 500
                """;
        return jdbc.query(sql, new MapSqlParameterSource()
                .addValue("seenAfter", Timestamp.from(clock.instant().minus(props.matching().dutyIdleTimeout())))
                .addValue("weight", totalWeightG).addValue("height", maxHeightMm)
                .addValue("p", wktPoint(point)).addValue("radius", radiusM), (rs, i) -> rs.getObject(1, UUID.class));
    }

    @Override
    @Transactional
    public void applyRating(UUID partnerId, int stars) {
        profiles.findById(partnerId).ifPresent(p -> p.addRating(stars));
    }

    @Override
    @Transactional
    public void adjustReliability(UUID partnerId, int delta, boolean countCancellation, boolean countCompletedLeg) {
        profiles.findById(partnerId).ifPresent(p -> p.adjust(delta, countCancellation, countCompletedLeg));
    }

    // ================================================================ helpers

    private PartnerProfile profile(UUID partnerId) {
        return profiles.findById(partnerId).orElseThrow(() ->
                new ApiException(ErrorCode.PARTNER_NOT_APPROVED, "Register as a delivery partner first"));
    }

    private Vehicle ownVehicle(UUID partnerId, UUID vehicleId) {
        return vehicles.findById(vehicleId).filter(v -> v.getPartnerId().equals(partnerId) && v.isActive())
                .orElseThrow(() -> ApiException.notFound("Vehicle"));
    }

    static String wktPoint(LatLng p) {
        return "POINT(%s %s)".formatted(p.lng(), p.lat());
    }

    static String wktLine(List<LatLng> pts) {
        return "LINESTRING(" + pts.stream().map(p -> p.lng() + " " + p.lat()).collect(Collectors.joining(",")) + ")";
    }

    private static PartnerSnapshot snapshot(PartnerProfile p) {
        return new PartnerSnapshot(p.getUserId(), p.getApprovalStatus().name(),
                p.getDefaultMode() == null ? null : p.getDefaultMode().name(), p.getMaxWeightG(), p.getMaxLengthMm(),
                p.getMaxWidthMm(), p.getMaxHeightMm(), p.getMaxParcels(), p.getRatingAvg(), p.getRatingCount(),
                p.getReliabilityPoints(), p.getCompletedLegs(), p.getCancellationCount());
    }

    private static VehicleView view(Vehicle v) {
        return new VehicleView(v.getId(), v.getPartnerId(), v.getType(), v.getName(), v.getRegNumber(), v.getColor(),
                v.isVerified(), v.isActive());
    }

    private static JourneyView view(PartnerJourney j) {
        return new JourneyView(j.getId(), j.getPartnerId(), j.getVehicleId(), j.getTravelMode(), Geo.latLng(j.getOrigin()),
                Geo.latLng(j.getDestination()), j.getOriginLabel(), j.getDestLabel(), Geo.points(j.getRoute()),
                j.getDepartureAt(), j.getArrivalAt(), j.getStatus().name());
    }

    private static LastLocation view(PartnerLastLocation l) {
        return new LastLocation(l.getPartnerId(), Geo.latLng(l.getPoint()),
                l.getHeadingDeg() == null ? null : l.getHeadingDeg().intValue(), l.getSpeedMps(), l.isAvailable(),
                l.getUpdatedAt(), Geo.latLng(l.getDutyPoint()), l.getDutyLabel());
    }

    record PartnerMe(PartnerSnapshot profile, String kycStatus, String handlingLimits, List<VehicleView> vehicles,
                     LastLocation location) {}

    record PartnerAdminRow(UUID partnerId, String fullName, String kycStatus, String approvalStatus, String defaultMode,
                           List<VehicleView> vehicles) {}
}
