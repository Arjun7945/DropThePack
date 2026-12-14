package com.dropthepack.shared.crypto;

import java.security.SecureRandom;

/** Cryptographically random numeric codes, opaque tokens and human-readable ids. */
public final class SecureCodes {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] PUBLIC_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private SecureCodes() {}

    /** A numeric code with exactly {@code digits} digits (leading zeros allowed). */
    public static String numeric(int digits) {
        StringBuilder sb = new StringBuilder(digits);
        for (int i = 0; i < digits; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }

    /** URL-safe random token with {@code bytes} bytes of entropy. */
    public static String token(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        return Hasher.base64Url(b);
    }

    /** e.g. DTP-7K4Q2M: no 0/O/1/I so it can be read out over the phone. */
    public static String publicCode() {
        StringBuilder sb = new StringBuilder("DTP-");
        for (int i = 0; i < 6; i++) {
            sb.append(PUBLIC_CODE_ALPHABET[RANDOM.nextInt(PUBLIC_CODE_ALPHABET.length)]);
        }
        return sb.toString();
    }
}
