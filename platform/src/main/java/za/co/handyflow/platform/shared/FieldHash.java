package za.co.handyflow.platform.shared;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

/**
 * A keyed hash of a value, so an encrypted column can still be checked for an exact match (for example "is this ID number already
 * on file") without keeping the value in the clear. HMAC-SHA-256 with a sub-key made from the encryption key and a purpose
 * name, so the hash of one kind of value can never be compared with the hash of another and the hash cannot be rebuilt without the key.
 * Spaces are dropped and letters upper-cased first, so " 8605 14 0123 082 " and "8605140123082" give the same hash.
 * Pure: nothing here reads configuration or the database.
 */
public final class FieldHash {

    private FieldHash() {}

    /** The hash as 64 lower-case hex characters, or null when there is nothing to hash. */
    public static String of(byte[] key, String purpose, String value) {
        String normalised = normalise(value);
        if (normalised == null) return null;
        if (key == null || key.length == 0) throw new IllegalArgumentException("A key is required");
        if (purpose == null || purpose.isBlank()) throw new IllegalArgumentException("A purpose is required");
        byte[] sub = hmac(key, ("handyflow:hash:" + purpose).getBytes(StandardCharsets.UTF_8));
        return hex(hmac(sub, normalised.getBytes(StandardCharsets.UTF_8)));
    }

    static String normalise(String value) {
        if (value == null) return null;
        String s = value.replaceAll("\\s", "");
        return s.isEmpty() ? null : s.toUpperCase(java.util.Locale.ROOT);
    }

    private static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA-256 is not available", e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder b = new StringBuilder(bytes.length * 2);
        for (byte x : bytes) b.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
        return b.toString();
    }
}
