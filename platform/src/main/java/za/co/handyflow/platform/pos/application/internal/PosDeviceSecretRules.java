package za.co.handyflow.platform.pos.application.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/** POS-7: the pure part of the till secrets (making, hashing, checking). */
final class PosDeviceSecretRules {
    private PosDeviceSecretRules() {}

    private static final SecureRandom RANDOM = new SecureRandom();

    static String newSecret() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return "pds_" + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String hash(String secret) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** No stored hash = the till predates secrets and is let through. Otherwise the sent secret must hash to it (compared in constant time). */
    static boolean matches(String storedHash, String supplied) {
        if (storedHash == null || storedHash.isBlank()) return true;
        if (supplied == null || supplied.isBlank() || supplied.length() > 200) return false;
        return MessageDigest.isEqual(storedHash.getBytes(StandardCharsets.UTF_8), hash(supplied.trim()).getBytes(StandardCharsets.UTF_8));
    }
}
