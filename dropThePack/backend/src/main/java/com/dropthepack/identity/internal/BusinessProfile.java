package com.dropthepack.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "business_profile")
class BusinessProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "business_name", nullable = false)
    private String businessName;

    private String gstin;

    @Column(name = "verification_status", nullable = false)
    private String verificationStatus = "PENDING";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected BusinessProfile() {}

    BusinessProfile(UUID userId) {
        this.userId = userId;
    }

    void update(String businessName, String gstin) {
        this.businessName = businessName;
        if (gstin == null ? this.gstin != null : !gstin.equals(this.gstin)) {
            this.verificationStatus = "PENDING";
        }
        this.gstin = gstin;
    }

    UUID getUserId() { return userId; }
    String getBusinessName() { return businessName; }
    String getGstin() { return gstin; }
    String getVerificationStatus() { return verificationStatus; }
}
