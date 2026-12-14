package com.dropthepack.partner.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "vehicle")
class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "partner_id", nullable = false)
    private UUID partnerId;

    @Column(nullable = false)
    private String type;

    private String name;

    @Column(name = "reg_number")
    private String regNumber;

    private String color;

    @Column(nullable = false)
    private boolean verified;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Vehicle() {}

    Vehicle(UUID partnerId, String type, String name, String regNumber, String color) {
        this.partnerId = partnerId;
        update(type, name, regNumber, color);
    }

    void update(String type, String name, String regNumber, String color) {
        this.type = type;
        this.name = name;
        String reg = regNumber == null || regNumber.isBlank() ? null : regNumber.replaceAll("[\\s-]", "").toUpperCase();
        if (reg != null && !reg.equals(this.regNumber)) {
            this.verified = false;
        }
        this.regNumber = reg;
        this.color = color;
    }

    void deactivate() { this.active = false; }
    void markVerified() { this.verified = true; }

    UUID getId() { return id; }
    UUID getPartnerId() { return partnerId; }
    String getType() { return type; }
    String getName() { return name; }
    String getRegNumber() { return regNumber; }
    String getColor() { return color; }
    boolean isVerified() { return verified; }
    boolean isActive() { return active; }
}
