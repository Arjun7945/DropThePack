package com.dropthepack;

import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.Hasher;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Inserts users, partners and media straight into the database, skipping OTP and KYC flows. */
@Component
public class TestData {

    private static final AtomicLong PHONE = new AtomicLong(System.nanoTime() % 1_000_000_000L);

    private final JdbcTemplate jdbc;
    private final FieldCipher cipher;
    private final Hasher hasher;

    public TestData(JdbcTemplate jdbc, FieldCipher cipher, Hasher hasher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.hasher = hasher;
    }

    public UUID verifiedUser(String name) {
        String phone = "+91" + (6_000_000_000L + PHONE.incrementAndGet() % 3_999_999_999L);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app_user (id, phone_enc, phone_hash, full_name, kyc_status) VALUES (?,?,?,?, 'VERIFIED')",
                id, cipher.encrypt(phone), hasher.hmac("phone", phone), name);
        jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?, 'SENDER')", id);
        return id;
    }

    /** An approved partner with a motorbike; returns {partnerId, vehicleId}. */
    public UUID[] partner(String name) {
        UUID id = verifiedUser(name);
        jdbc.update("""
                INSERT INTO partner_profile (user_id, approval_status, default_mode, max_weight_g, max_length_mm,
                    max_width_mm, max_height_mm, max_parcels, approved_at)
                VALUES (?, 'APPROVED', 'MOTORBIKE', 10000, 600, 500, 400, 3, now())
                """, id);
        jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?, 'PARTNER')", id);
        UUID vehicle = UUID.randomUUID();
        jdbc.update("INSERT INTO vehicle (id, partner_id, type, reg_number) VALUES (?,?, 'MOTORBIKE', ?)",
                vehicle, id, "KL" + (vehicle.getMostSignificantBits() & 0xffffff));
        return new UUID[] {id, vehicle};
    }

    public UUID uploadedPhoto(UUID owner, String purpose) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO media_asset (id, owner_id, purpose, storage_key, content_type, size_bytes, status)
                VALUES (?,?,?,?, 'image/jpeg', 100, 'UPLOADED')
                """, id, owner, purpose, "test/" + id);
        return id;
    }
}
