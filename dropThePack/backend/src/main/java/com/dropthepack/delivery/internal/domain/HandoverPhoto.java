package com.dropthepack.delivery.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "handover_photo")
public class HandoverPhoto {

    public enum Kind { CONDITION, ISSUE_DETAIL, CLOSING }

    @EmbeddedId
    private Key id;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "taken_by", nullable = false)
    private UUID takenBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected HandoverPhoto() {}

    public HandoverPhoto(UUID handoverId, UUID mediaId, Kind kind, UUID takenBy) {
        this.id = new Key(handoverId, mediaId);
        this.kind = kind;
        this.takenBy = takenBy;
    }

    public UUID getHandoverId() { return id.handoverId; }
    public UUID getMediaId() { return id.mediaId; }
    public Kind getKind() { return kind; }
    public UUID getTakenBy() { return takenBy; }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "handover_id")
        private UUID handoverId;
        @Column(name = "media_id")
        private UUID mediaId;

        protected Key() {}

        public Key(UUID handoverId, UUID mediaId) {
            this.handoverId = handoverId;
            this.mediaId = mediaId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.handoverId.equals(handoverId) && k.mediaId.equals(mediaId);
        }

        @Override
        public int hashCode() {
            return handoverId.hashCode() * 31 + mediaId.hashCode();
        }
    }
}
