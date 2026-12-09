package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure rules for moving workpaper file bytes into the Documents service.
 * The checks here are a pre-check so people can see, before anything is copied, which files the Documents service will not take. The Documents service
 * stays the authority: if it refuses a file at copy time the item goes to manual review, never forced through, and the source is never touched.
 */
public final class DocumentMigrationRules {
    private DocumentMigrationRules() {}

    public static final long MAX_BYTES = 10L * 1024 * 1024; // the Documents service limit

    public static final Set<String> STATUSES = Set.of("PENDING", "COPYING", "COPIED", "VERIFIED", "CUTOVER", "FAILED", "VERIFICATION_FAILED", "MANUAL_REVIEW_REQUIRED", "EXCLUDED");

    private static final Map<String, Set<String>> MOVES = Map.of(
            "PENDING", Set.of("COPYING", "EXCLUDED"),
            "COPYING", Set.of("COPIED", "FAILED", "MANUAL_REVIEW_REQUIRED"),
            "COPIED", Set.of("VERIFIED", "VERIFICATION_FAILED"),
            "VERIFIED", Set.of("CUTOVER", "EXCLUDED"),
            "CUTOVER", Set.of("VERIFIED"),                                   // rolling back goes to VERIFIED: the copy is still good, reads go back to the database
            "FAILED", Set.of("PENDING", "EXCLUDED"),
            "VERIFICATION_FAILED", Set.of("PENDING", "MANUAL_REVIEW_REQUIRED", "EXCLUDED"),
            "MANUAL_REVIEW_REQUIRED", Set.of("PENDING", "EXCLUDED"),
            "EXCLUDED", Set.of("PENDING"));

    public static boolean moveAllowed(String from, String to) { return from != null && MOVES.getOrDefault(from, Set.of()).contains(to); }

    public record Verdict(String status, String reason) {}

    /** What the stored bytes look like: the facts discovery gathers about one stored file. */
    public record Facts(boolean hasContent, boolean decodable, long sizeBytes, String sniffedType, String recordedSha256, String actualSha256) {}

    /** The type the first bytes show, or null when the Documents service would not accept it. */
    public static String sniff(byte[] c, String fileName) {
        if (c == null || c.length < 12) return null;
        if (c[0] == '%' && c[1] == 'P' && c[2] == 'D' && c[3] == 'F' && c[4] == '-') return "application/pdf";
        if ((c[0] & 0xFF) == 0xFF && (c[1] & 0xFF) == 0xD8 && (c[2] & 0xFF) == 0xFF) return "image/jpeg";
        if ((c[0] & 0xFF) == 0x89 && c[1] == 'P' && c[2] == 'N' && c[3] == 'G') return "image/png";
        if (c[0] == 'R' && c[1] == 'I' && c[2] == 'F' && c[3] == 'F' && c[8] == 'W' && c[9] == 'E' && c[10] == 'B' && c[11] == 'P') return "image/webp";
        if (c[0] == 'P' && c[1] == 'K' && c[2] == 3 && c[3] == 4) {
            String n = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
            if (n.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            if (n.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        return null;
    }

    /** Where a discovered file starts: ready to copy, or held for a person with the reason. Nothing here deletes or changes the source. */
    public static Verdict classify(Facts f, String fileName) {
        if (!f.hasContent()) return new Verdict("MANUAL_REVIEW_REQUIRED", "No file is stored for this version.");
        if (!f.decodable()) return new Verdict("MANUAL_REVIEW_REQUIRED", "The stored file cannot be read (damaged encoding).");
        if (f.sizeBytes() <= 0) return new Verdict("MANUAL_REVIEW_REQUIRED", "The stored file is empty.");
        if (f.sizeBytes() > MAX_BYTES) return new Verdict("MANUAL_REVIEW_REQUIRED", "The file is larger than the Documents service accepts (10 MB).");
        if (f.sniffedType() == null) return new Verdict("MANUAL_REVIEW_REQUIRED", "The Documents service does not accept this kind of file (PDF, JPEG, PNG, WebP, Word and Excel only).");
        if (f.recordedSha256() != null && !f.recordedSha256().isBlank() && !f.recordedSha256().equalsIgnoreCase(f.actualSha256()))
            return new Verdict("MANUAL_REVIEW_REQUIRED", "The checksum recorded at upload does not match the stored file: the source itself has changed or is damaged.");
        if (f.recordedSha256() == null || f.recordedSha256().isBlank())
            return new Verdict("PENDING", "No checksum was recorded at upload; the one taken now will be the reference.");
        return new Verdict("PENDING", null);
    }

    /** Whole-number percent done, counting verified and cut over as done; excluded items are left out of the count. */
    public static int percentDone(Map<String, Integer> byStatus) {
        int excluded = byStatus.getOrDefault("EXCLUDED", 0);
        int total = byStatus.values().stream().mapToInt(Integer::intValue).sum() - excluded;
        if (total <= 0) return 0;
        return (int) Math.floor(100.0 * (byStatus.getOrDefault("VERIFIED", 0) + byStatus.getOrDefault("CUTOVER", 0)) / total);
    }

    /** Statuses that still need somebody's attention before cleanup could ever be considered. */
    public static final List<String> NEEDS_ATTENTION = List.of("FAILED", "VERIFICATION_FAILED", "MANUAL_REVIEW_REQUIRED");
}
