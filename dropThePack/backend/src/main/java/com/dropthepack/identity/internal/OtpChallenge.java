package com.dropthepack.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "otp_challenge")
class OtpChallenge {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "phone_hash", nullable = false, columnDefinition = "bpchar(64)")
    private String phoneHash;

    @Column(nullable = false)
    private String purpose = "LOGIN";

    @Column(name = "code_hash", nullable = false, columnDefinition = "bpchar(64)")
    private String codeHash;

    @Column(nullable = false)
    private short attempts;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected OtpChallenge() {}

    OtpChallenge(String phoneHash, String codeHash, Instant expiresAt) {
        this.phoneHash = phoneHash;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
    }

    UUID getId() { return id; }
    String getPhoneHash() { return phoneHash; }
    String getCodeHash() { return codeHash; }
    short getAttempts() { return attempts; }
    Instant getExpiresAt() { return expiresAt; }
    Instant getConsumedAt() { return consumedAt; }
    void failedAttempt() { attempts++; }
    void consume(Instant at) { consumedAt = at; }
}
