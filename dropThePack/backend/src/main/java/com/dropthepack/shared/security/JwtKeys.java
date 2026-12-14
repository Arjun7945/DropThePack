package com.dropthepack.shared.security;

import com.dropthepack.shared.config.DtpProperties;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

final class JwtKeys {

    private JwtKeys() {}

    static SecretKey hmacKey(DtpProperties props) {
        String secret = props.security().jwtSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("DTP_JWT_SECRET is not set");
        }
        byte[] bytes = Base64.getDecoder().decode(secret.trim());
        if (bytes.length < 32) {
            throw new IllegalStateException("DTP_JWT_SECRET must be at least 32 bytes (base64 encoded)");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
