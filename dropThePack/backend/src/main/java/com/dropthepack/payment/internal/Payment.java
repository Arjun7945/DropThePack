package com.dropthepack.payment.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment")
class Payment {

    enum Status { CREATED, CAPTURED, FAILED, REFUNDED, PARTIALLY_REFUNDED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Column(name = "payer_id", nullable = false)
    private UUID payerId;

    @Column(nullable = false)
    private String kind;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "refunded_paise", nullable = false)
    private long refundedPaise;

    @Column(nullable = false, columnDefinition = "bpchar(3)")
    private String currency = "INR";

    @Column(nullable = false)
    private String provider;

    @Column(name = "provider_order_id", nullable = false)
    private String providerOrderId;

    @Column(name = "provider_payment_id")
    private String providerPaymentId;

    @Column(nullable = false)
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Status status = Status.CREATED;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private long version;

    protected Payment() {}

    Payment(UUID shipmentId, UUID payerId, String kind, long amountPaise, String provider, String providerOrderId) {
        this.shipmentId = shipmentId;
        this.payerId = payerId;
        this.kind = kind;
        this.amountPaise = amountPaise;
        this.provider = provider;
        this.providerOrderId = providerOrderId;
    }

    void captured(String providerPaymentId) {
        this.providerPaymentId = providerPaymentId;
        this.status = Status.CAPTURED;
        this.updatedAt = Instant.now();
    }

    void failed(String reason) {
        this.status = Status.FAILED;
        this.failureReason = reason == null ? null : reason.substring(0, Math.min(200, reason.length()));
        this.updatedAt = Instant.now();
    }

    private static final String DUPLICATE_PENDING = "Duplicate payment; refund pending";

    /** A second successful payment for the same thing: kept out of escrow and refunded. */
    void duplicate(String providerPaymentId) {
        this.providerPaymentId = providerPaymentId;
        this.status = Status.FAILED;
        this.failureReason = DUPLICATE_PENDING;
        this.updatedAt = Instant.now();
    }

    boolean isDuplicatePendingRefund() {
        return status == Status.FAILED && DUPLICATE_PENDING.equals(failureReason);
    }

    void duplicateRefunded() {
        this.failureReason = "Duplicate payment; refunded";
        this.updatedAt = Instant.now();
    }

    void refunded(long paise) {
        this.refundedPaise += paise;
        this.status = refundedPaise >= amountPaise ? Status.REFUNDED : Status.PARTIALLY_REFUNDED;
        this.updatedAt = Instant.now();
    }

    boolean isCaptured() {
        return status == Status.CAPTURED || status == Status.REFUNDED || status == Status.PARTIALLY_REFUNDED;
    }

    long refundable() {
        return isCaptured() ? amountPaise - refundedPaise : 0;
    }

    UUID getId() { return id; }
    UUID getShipmentId() { return shipmentId; }
    UUID getPayerId() { return payerId; }
    String getKind() { return kind; }
    long getAmountPaise() { return amountPaise; }
    long getRefundedPaise() { return refundedPaise; }
    String getCurrency() { return currency; }
    String getProvider() { return provider; }
    String getProviderOrderId() { return providerOrderId; }
    String getProviderPaymentId() { return providerPaymentId; }
    Status getStatus() { return status; }
    String getFailureReason() { return failureReason; }
    Instant getCreatedAt() { return createdAt; }
}
