package com.dropthepack.partner.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "partner_last_location")
class PartnerLastLocation {

    @Id
    @Column(name = "partner_id")
    private UUID partnerId;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(columnDefinition = "geography(Point,4326)")
    private Point point;

    @Column(name = "heading_deg")
    private Short headingDeg;

    @Column(name = "speed_mps")
    private Float speedMps;

    @Column(nullable = false)
    private boolean available;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** The place chosen to work around; null while the live position is used. */
    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(name = "duty_point", columnDefinition = "geography(Point,4326)")
    private Point dutyPoint;

    @Column(name = "duty_label")
    private String dutyLabel;

    /** When the partner's app was last heard from while on duty. */
    @Column(name = "duty_seen_at")
    private Instant dutySeenAt;

    protected PartnerLastLocation() {}

    PartnerLastLocation(UUID partnerId) {
        this.partnerId = partnerId;
    }

    void update(Point point, Integer headingDeg, Float speedMps, Instant at) {
        if (updatedAt != null && at.isBefore(updatedAt)) {
            return; // out-of-order ping
        }
        this.point = point;
        this.headingDeg = headingDeg == null ? null : headingDeg.shortValue();
        this.speedMps = speedMps;
        this.updatedAt = at;
    }

    /** On duty around {@code place}, or around the live position when it is null. */
    void startDuty(Point place, String label, Instant now) {
        this.available = true;
        this.dutyPoint = place;
        this.dutyLabel = place == null ? null : label;
        this.dutySeenAt = now;
    }

    void seen(Instant now) {
        if (available) {
            this.dutySeenAt = now;
        }
    }

    void endDuty() {
        this.available = false;
        this.dutyPoint = null;
        this.dutyLabel = null;
        this.dutySeenAt = null;
    }

    Point getDutyPoint() { return dutyPoint; }
    String getDutyLabel() { return dutyLabel; }

    UUID getPartnerId() { return partnerId; }
    Point getPoint() { return point; }
    Short getHeadingDeg() { return headingDeg; }
    Float getSpeedMps() { return speedMps; }
    boolean isAvailable() { return available; }
    Instant getUpdatedAt() { return updatedAt; }
}
