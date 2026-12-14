package com.travel.travelapp.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Bearer tokens for guest seat locks.
 *
 * <p>A token is 32 random bytes (256 bits), so it cannot be guessed. Only its SHA-256 is stored:
 * a database leak then reveals no usable token. A slow hash such as BCrypt is unnecessary here,
 * because that only helps against guessing low-entropy secrets like passwords.
 */
public final class GuestBookingTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private GuestBookingTokens() {
    }

    /** A fresh URL-safe token (43 characters). */
    public static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Lower-case hex SHA-256 of the token (64 characters), the form stored in the database. */
    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", ex);
        }
    }

    /** Constant-time comparison, so response timing does not reveal how much of a hash matched. */
    public static boolean matches(String token, String expectedHash) {
        if (token == null || token.isBlank() || expectedHash == null) {
            return false;
        }
        return MessageDigest.isEqual(
                hash(token.trim()).getBytes(StandardCharsets.US_ASCII),
                expectedHash.getBytes(StandardCharsets.US_ASCII));
    }
}
