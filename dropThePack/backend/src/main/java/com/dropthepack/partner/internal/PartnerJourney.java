package com.dropthepack.partner.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "partner_journey")
class PartnerJourney {

    enum Status { PLANNED, IN_PROGRESS, COMPLETED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "partner_id", nullable = false)
    private UUID partnerId;

    @Column(name = "vehicle_id")
    private UUID vehicleId;

    @Column(name = "travel_mode", nullable = false)
    private String travelMode;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point,4326)")
    private Point origin;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point,4326)")
    private Point destination;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(LineString,4326)")
    private LineString route;

    @Column(name = "origin_label")
    private String originLabel;

    @Column(name = "dest_label")
    private String destLabel;

    @Column(name = "departure_at", nullable = false)
    private Instant departureAt;

    @Column(name = "arrival_at", nullable = false)
    private Instant arrivalAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PLANNED;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected PartnerJourney() {}

    PartnerJourney(UUID partnerId, UUID vehicleId, String travelMode, Point origin, Point destination, LineString route,
                   String originLabel, String destLabel, Instant departureAt, Instant arrivalAt) {
        this.partnerId = partnerId;
        this.vehicleId = vehicleId;
        this.travelMode = travelMode;
        this.origin = origin;
        this.destination = destination;
        this.route = route;
        this.originLabel = originLabel;
        this.destLabel = destLabel;
        this.departureAt = departureAt;
        this.arrivalAt = arrivalAt;
    }

    void setStatus(Status status) { this.status = status; }

    UUID getId() { return id; }
    UUID getPartnerId() { return partnerId; }
    UUID getVehicleId() { return vehicleId; }
    String getTravelMode() { return travelMode; }
    Point getOrigin() { return origin; }
    Point getDestination() { return destination; }
    LineString getRoute() { return route; }
    String getOriginLabel() { return originLabel; }
    String getDestLabel() { return destLabel; }
    Instant getDepartureAt() { return departureAt; }
    Instant getArrivalAt() { return arrivalAt; }
    Status getStatus() { return status; }
}
