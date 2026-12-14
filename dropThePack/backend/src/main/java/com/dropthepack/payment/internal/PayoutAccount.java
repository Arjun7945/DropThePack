package com.dropthepack.payment.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Where a partner's earnings are paid: a UPI id or a bank account (stored encrypted). */
@Entity
@Table(name = "partner_payout_account")
class PayoutAccount {

    @Id
    @Column(name = "partner_id")
    private UUID partnerId;

    @Column(nullable = false)
    private String method;

    @Column(name = "account_enc", nullable = false)
    private byte[] accountEnc;

    private String ifsc;

    @Column(name = "provider_account_id")
    private String providerAccountId;

    @Column(name = "masked_display", nullable = false)
    private String maskedDisplay;

    @Column(nullable = false)
    private boolean verified;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected PayoutAccount() {}

    PayoutAccount(UUID partnerId) {
        this.partnerId = partnerId;
    }

    void set(String method, byte[] accountEnc, String ifsc, String maskedDisplay) {
        this.method = method;
        this.accountEnc = accountEnc;
        this.ifsc = ifsc;
        this.maskedDisplay = maskedDisplay;
        this.providerAccountId = null;
        this.verified = false;
    }

    void linked(String providerAccountId) {
        this.providerAccountId = providerAccountId;
        this.verified = true;
    }

    UUID getPartnerId() { return partnerId; }
    String getMethod() { return method; }
    byte[] getAccountEnc() { return accountEnc; }
    String getIfsc() { return ifsc; }
    String getProviderAccountId() { return providerAccountId; }
    String getMaskedDisplay() { return maskedDisplay; }
    boolean isVerified() { return verified; }
}
