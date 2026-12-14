package com.dropthepack.media.internal;

import com.dropthepack.media.MediaPurpose;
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
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "media_asset")
class MediaAsset {

    enum Status { PENDING, UPLOADED, DELETED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MediaPurpose purpose;

    @Column(name = "storage_key", nullable = false, unique = true)
    private String storageKey;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(name = "captured_at")
    private Instant capturedAt;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(name = "captured_point", columnDefinition = "geography(Point,4326)")
    private Point capturedPoint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected MediaAsset() {}

    MediaAsset(UUID ownerId, MediaPurpose purpose, String storageKey, String contentType, int sizeBytes,
               Instant capturedAt, Point capturedPoint) {
        this.ownerId = ownerId;
        this.purpose = purpose;
        this.storageKey = storageKey;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.capturedAt = capturedAt;
        this.capturedPoint = capturedPoint;
    }

    void markUploaded() {
        this.status = Status.UPLOADED;
    }

    UUID getId() { return id; }
    UUID getOwnerId() { return ownerId; }
    MediaPurpose getPurpose() { return purpose; }
    String getStorageKey() { return storageKey; }
    String getContentType() { return contentType; }
    int getSizeBytes() { return sizeBytes; }
    Status getStatus() { return status; }
}
