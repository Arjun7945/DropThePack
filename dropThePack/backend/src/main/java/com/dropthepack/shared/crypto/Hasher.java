package com.dropthepack.shared.crypto;

import com.dropthepack.shared.config.DtpProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Keyed HMAC-SHA256 for lookups (phone hash) and secrets that are only ever compared (OTPs, tokens). */
@Component
public class Hasher {

    private final byte[] key;

    public Hasher(DtpProperties props) {
        String encoded = props.security().hmacKey();
        if (encoded == null || encoded.isBlank()) {
            throw new IllegalStateException("DTP_HMAC_KEY is not set");
        }
        this.key = Base64.getDecoder().decode(encoded.trim());
        if (key.length < 32) {
            throw new IllegalStateException("DTP_HMAC_KEY must be at least 32 bytes, base64 encoded");
        }
    }

    /** 64 lowercase hex characters. */
    public String hmac(String purpose, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            mac.update(purpose.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean matches(String purpose, String candidate, String expectedHash) {
        if (candidate == null || expectedHash == null) {
            return false;
        }
        return MessageDigest.isEqual(hmac(purpose, candidate).getBytes(StandardCharsets.US_ASCII),
                expectedHash.getBytes(StandardCharsets.US_ASCII));
    }

    public static String hmacSha256Hex(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    public static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
