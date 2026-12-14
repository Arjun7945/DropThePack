package com.dropthepack.delivery.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;

/** Append-only timeline entry shown to the sender and to support. */
@Entity
@Table(name = "shipment_event")
public class ShipmentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Column(nullable = false)
    private String type;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(nullable = false)
    private String message;

    @Column(nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String payload = "{}";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ShipmentEvent() {}

    public ShipmentEvent(UUID shipmentId, String type, UUID actorId, String message, String payload) {
        this.shipmentId = shipmentId;
        this.type = type;
        this.actorId = actorId;
        this.message = message.length() > 300 ? message.substring(0, 300) : message;
        this.payload = payload == null ? "{}" : payload;
    }

    public Long getId() { return id; }
    public UUID getShipmentId() { return shipmentId; }
    public String getType() { return type; }
    public UUID getActorId() { return actorId; }
    public String getMessage() { return message; }
    public String getPayload() { return payload; }
    public Instant getCreatedAt() { return createdAt; }
}
