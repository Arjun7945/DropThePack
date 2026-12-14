package com.dropthepack.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "address")
class Address {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String label;

    @Column(nullable = false)
    private String kind;

    @Column(name = "line_enc", nullable = false)
    private byte[] lineEnc;

    @Column(name = "place_label")
    private String placeLabel;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point,4326)")
    private Point point;

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "contact_phone_enc")
    private byte[] contactPhoneEnc;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Address() {}

    Address(UUID userId, String label, String kind, byte[] lineEnc, String placeLabel, Point point,
            String contactName, byte[] contactPhoneEnc) {
        this.userId = userId;
        this.label = label;
        this.kind = kind;
        this.lineEnc = lineEnc;
        this.placeLabel = placeLabel;
        this.point = point;
        this.contactName = contactName;
        this.contactPhoneEnc = contactPhoneEnc;
    }

    UUID getId() { return id; }
    UUID getUserId() { return userId; }
    String getLabel() { return label; }
    String getKind() { return kind; }
    byte[] getLineEnc() { return lineEnc; }
    String getPlaceLabel() { return placeLabel; }
    Point getPoint() { return point; }
    String getContactName() { return contactName; }
    byte[] getContactPhoneEnc() { return contactPhoneEnc; }
}
