package com.dropthepack.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "kyc_verification")
class KycVerification {

    enum Provider { DIGILOCKER, MANUAL }

    enum DocType { AADHAAR, DRIVING_LICENCE, PAN, VOTER_ID, PASSPORT }

    enum Status { INITIATED, PENDING_REVIEW, VERIFIED, REJECTED, EXPIRED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false)
    private DocType docType;

    @Column(name = "doc_ref_masked")
    private String docRefMasked;

    @Column(name = "provider_ref")
    private String providerRef;

    @Column(name = "verified_name")
    private String verifiedName;

    @Column(name = "verified_dob")
    private LocalDate verifiedDob;

    @Column(name = "doc_media_id")
    private UUID docMediaId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "consent_at", nullable = false)
    private Instant consentAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected KycVerification() {}

    static KycVerification digilocker(UUID userId, String providerRef, Instant consentAt) {
        KycVerification k = new KycVerification();
        k.userId = userId;
        k.provider = Provider.DIGILOCKER;
        k.docType = DocType.AADHAAR;
        k.providerRef = providerRef;
        k.status = Status.INITIATED;
        k.consentAt = consentAt;
        return k;
    }

    static KycVerification manual(UUID userId, DocType docType, UUID mediaId, Instant consentAt) {
        KycVerification k = new KycVerification();
        k.userId = userId;
        k.provider = Provider.MANUAL;
        k.docType = docType;
        k.docMediaId = mediaId;
        k.status = Status.PENDING_REVIEW;
        k.consentAt = consentAt;
        return k;
    }

    void verified(String name, LocalDate dob, String masked) {
        this.status = Status.VERIFIED;
        this.verifiedName = name;
        this.verifiedDob = dob;
        this.docRefMasked = masked;
    }

    void reviewed(UUID adminId, boolean approve, String reason, Instant at) {
        this.reviewedBy = adminId;
        this.reviewedAt = at;
        if (approve) {
            this.status = Status.VERIFIED;
        } else {
            this.status = Status.REJECTED;
            this.rejectReason = reason;
        }
    }

    void failed(String reason) {
        this.status = Status.REJECTED;
        this.rejectReason = reason;
    }

    void forgetDocument() { this.docMediaId = null; }

    UUID getId() { return id; }
    UUID getUserId() { return userId; }
    Provider getProvider() { return provider; }
    DocType getDocType() { return docType; }
    String getDocRefMasked() { return docRefMasked; }
    String getProviderRef() { return providerRef; }
    String getVerifiedName() { return verifiedName; }
    LocalDate getVerifiedDob() { return verifiedDob; }
    UUID getDocMediaId() { return docMediaId; }
    Status getStatus() { return status; }
    String getRejectReason() { return rejectReason; }
    Instant getCreatedAt() { return createdAt; }
}
