package za.co.handyflow.platform.creative.application.internal;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Checks that the file kept for a proof is still the one that was approved. Pure. */
public final class CreCertificateRules {

    private CreCertificateRules() {}

    public static final String VERIFIED = "VERIFIED";
    public static final String MISMATCH = "MISMATCH";
    public static final String NOT_RECORDED = "NOT_RECORDED";
    public static final String UNREADABLE = "UNREADABLE";

    /**
     * VERIFIED when the bytes hash to the checksum recorded at upload, MISMATCH when they do not, NOT_RECORDED for an older proof that never
     * had a checksum, and UNREADABLE when the file could not be read at all. A missing checksum is never reported as verified.
     */
    public static String integrity(String recordedChecksum, byte[] bytes) {
        if (recordedChecksum == null || recordedChecksum.isBlank()) return NOT_RECORDED;
        if (bytes == null) return UNREADABLE;
        return recordedChecksum.equalsIgnoreCase(sha256(bytes)) ? VERIFIED : MISMATCH;
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String label(String integrity) {
        return switch (integrity) {
            case VERIFIED -> "Verified: the stored file matches the checksum recorded when it was uploaded.";
            case MISMATCH -> "WARNING: the stored file does NOT match the checksum recorded when it was uploaded.";
            case NOT_RECORDED -> "Not available: this proof was uploaded before checksums were recorded.";
            default -> "Not available: the stored file could not be read just now.";
        };
    }

    /** A short reference for quoting: the first 8 characters of the proof id, upper case. */
    public static String reference(java.util.UUID proofId) {
        return proofId.toString().substring(0, 8).toUpperCase();
    }
}
