package com.dropthepack.identity.internal;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "app_user")
class AppUser {

    enum KycStatus { NONE, PENDING, VERIFIED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "phone_enc", nullable = false)
    private byte[] phoneEnc;

    @Column(name = "phone_hash", nullable = false, unique = true, length = 64, columnDefinition = "bpchar(64)")
    private String phoneHash;

    @Column(name = "full_name", nullable = false)
    private String fullName = "";

    private String email;

    @Column(name = "photo_media_id")
    private UUID photoMediaId;

    @Column(nullable = false)
    private String status = "ACTIVE";

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "kyc_status", nullable = false)
    private KycStatus kycStatus = KycStatus.NONE;

    @Column(name = "emergency_contact_enc")
    private byte[] emergencyContactEnc;

    @Column(name = "phone_verified_at")
    private Instant phoneVerifiedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role")
    private Set<String> roles = new HashSet<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private long version;

    protected AppUser() {}

    AppUser(byte[] phoneEnc, String phoneHash) {
        this.phoneEnc = phoneEnc;
        this.phoneHash = phoneHash;
    }

    void touch() { this.updatedAt = Instant.now(); }

    UUID getId() { return id; }
    byte[] getPhoneEnc() { return phoneEnc; }
    String getPhoneHash() { return phoneHash; }
    String getFullName() { return fullName; }
    void setFullName(String fullName) { this.fullName = fullName; touch(); }
    String getEmail() { return email; }
    void setEmail(String email) { this.email = email; touch(); }
    UUID getPhotoMediaId() { return photoMediaId; }
    void setPhotoMediaId(UUID photoMediaId) { this.photoMediaId = photoMediaId; touch(); }
    String getStatus() { return status; }
    KycStatus getKycStatus() { return kycStatus; }
    void setKycStatus(KycStatus kycStatus) { this.kycStatus = kycStatus; touch(); }
    byte[] getEmergencyContactEnc() { return emergencyContactEnc; }
    void setEmergencyContactEnc(byte[] v) { this.emergencyContactEnc = v; touch(); }
    void markPhoneVerified() { this.phoneVerifiedAt = Instant.now(); }
    Set<String> getRoles() { return roles; }
    boolean isActive() { return "ACTIVE".equals(status); }
}
