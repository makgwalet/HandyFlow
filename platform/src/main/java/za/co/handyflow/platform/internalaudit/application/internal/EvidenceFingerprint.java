package za.co.handyflow.platform.internalaudit.application.internal;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * SHA-256 fingerprints for evidence files. A matching fingerprint shows the file has not changed since it was recorded; it does not show the
 * file was genuine to begin with. Pure logic, no database.
 */
public final class EvidenceFingerprint {
    private EvidenceFingerprint() {}

    public enum Result { MATCH, MISMATCH, NOT_RECORDED }

    public static String sha256Hex(byte[] bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The fingerprint of base64 content, or null when the content is empty or is not valid base64. */
    public static String fromBase64(String base64) {
        if (base64 == null || base64.isBlank()) return null;
        try {
            return sha256Hex(Base64.getDecoder().decode(base64));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** NOT_RECORDED when no fingerprint was kept; otherwise whether the file as it is now still has it. */
    public static Result compare(String recorded, String current) {
        if (recorded == null || recorded.isBlank()) return Result.NOT_RECORDED;
        return recorded.equalsIgnoreCase(current) ? Result.MATCH : Result.MISMATCH;
    }
}
