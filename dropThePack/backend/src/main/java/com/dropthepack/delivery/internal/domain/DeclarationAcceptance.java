package com.dropthepack.delivery.internal.domain;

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

/** Legal evidence that the sender accepted a declaration: who, when, from where, and which text version. */
@Entity
@Table(name = "declaration_acceptance")
public class DeclarationAcceptance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Declaration declaration;

    @Column(name = "text_version", nullable = false)
    private String textVersion;

    @Column(name = "accepted_by", nullable = false)
    private UUID acceptedBy;

    @Column(name = "accepted_at", nullable = false)
    private Instant acceptedAt = Instant.now();

    @Column(name = "ip_address")
    private String ipAddress;

    protected DeclarationAcceptance() {}

    public DeclarationAcceptance(UUID shipmentId, Declaration declaration, String textVersion, UUID acceptedBy,
                                 String ipAddress) {
        this.shipmentId = shipmentId;
        this.declaration = declaration;
        this.textVersion = textVersion;
        this.acceptedBy = acceptedBy;
        this.ipAddress = ipAddress;
    }

    public Declaration getDeclaration() { return declaration; }
    public String getTextVersion() { return textVersion; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public UUID getAcceptedBy() { return acceptedBy; }
}
