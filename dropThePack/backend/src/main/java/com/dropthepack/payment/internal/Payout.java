package com.dropthepack.payment.internal;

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

@Entity
@Table(name = "payout")
class Payout {

    enum Status { REQUESTED, PROCESSING, PAID, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "partner_id", nullable = false)
    private UUID partnerId;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.REQUESTED;

    @Column(name = "provider_ref")
    private String providerRef;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt = Instant.now();

    @Column(name = "paid_at")
    private Instant paidAt;

    protected Payout() {}

    Payout(UUID partnerId, long amountPaise) {
        this.partnerId = partnerId;
        this.amountPaise = amountPaise;
    }

    void processing(String ref) {
        this.providerRef = ref;
        this.status = Status.PROCESSING;
    }

    void paid(Instant at) {
        this.status = Status.PAID;
        this.paidAt = at;
    }

    void failed() {
        this.status = Status.FAILED;
    }

    UUID getId() { return id; }
    UUID getPartnerId() { return partnerId; }
    long getAmountPaise() { return amountPaise; }
    Status getStatus() { return status; }
    String getProviderRef() { return providerRef; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getPaidAt() { return paidAt; }
}
