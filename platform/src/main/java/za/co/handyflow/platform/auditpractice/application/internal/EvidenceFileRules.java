package za.co.handyflow.platform.auditpractice.application.internal;

import za.co.handyflow.platform.shared.FileSignatureRules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Rules for evidence files kept on the platform: what is accepted, the content hash, and the stored name. */
public final class EvidenceFileRules {
    private EvidenceFileRules() {}

    /** Matches the platform's upload limit. */
    public static final long MAX_BYTES = 10L * 1024 * 1024;

    /** What is wrong with the upload, in words for the person; null when it can be stored. Checks the size, then the name against the file's own first bytes. */
    public static String fileProblem(String fileName, long size, byte[] head) {
        if (fileName == null || fileName.isBlank()) return "The file needs a name.";
        if (size <= 0) return "Choose a file to upload.";
        if (size > MAX_BYTES) return "The file is larger than " + (MAX_BYTES / (1024 * 1024)) + " MB.";
        return FileSignatureRules.problem(fileName, head == null ? new byte[0] : head, FileSignatureRules.DOCUMENT_TYPES);
    }

    /** A file name with no folders or control characters, at most 200 characters. */
    public static String safeFileName(String raw) {
        if (raw == null) return null;
        String s = raw.replace('\\', '/');
        s = s.substring(s.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "_").trim();
        if (s.length() > 200) s = s.substring(s.length() - 200);
        return s.isEmpty() ? null : s;
    }

    public static String sha256(byte[] content) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(content);
            StringBuilder b = new StringBuilder(64);
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** True when the bytes still hash to the recorded value. */
    public static boolean intact(byte[] content, String recordedSha256) {
        return recordedSha256 != null && recordedSha256.equalsIgnoreCase(sha256(content));
    }
}
