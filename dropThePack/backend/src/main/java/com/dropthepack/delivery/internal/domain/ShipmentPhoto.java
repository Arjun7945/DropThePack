package com.dropthepack.delivery.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.UUID;

@Entity
@Table(name = "shipment_photo")
public class ShipmentPhoto {

    @EmbeddedId
    private Key id;

    @Column(name = "sort_order", nullable = false)
    private short sortOrder;

    protected ShipmentPhoto() {}

    public ShipmentPhoto(UUID shipmentId, UUID mediaId, int sortOrder) {
        this.id = new Key(shipmentId, mediaId);
        this.sortOrder = (short) sortOrder;
    }

    public UUID getShipmentId() { return id.shipmentId; }
    public UUID getMediaId() { return id.mediaId; }
    public int getSortOrder() { return sortOrder; }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "shipment_id")
        private UUID shipmentId;
        @Column(name = "media_id")
        private UUID mediaId;

        protected Key() {}

        public Key(UUID shipmentId, UUID mediaId) {
            this.shipmentId = shipmentId;
            this.mediaId = mediaId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.shipmentId.equals(shipmentId) && k.mediaId.equals(mediaId);
        }

        @Override
        public int hashCode() {
            return shipmentId.hashCode() * 31 + mediaId.hashCode();
        }
    }
}
