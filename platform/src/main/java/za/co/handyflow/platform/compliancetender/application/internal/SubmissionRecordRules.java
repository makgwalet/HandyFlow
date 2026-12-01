package za.co.handyflow.platform.compliancetender.application.internal;

import java.time.Instant;
import java.util.Set;

/**
 * The rules for a tender's submission records, kept free of Spring and the database so they can be tested alone.
 * <p>
 * A record says how and where the bid was handed in. It never changes what the tender's own status says; it adds the proof. Only a receipt file moves a
 * record to RECEIPT_CONFIRMED: a confirmation number on its own is what the person typed, not evidence.
 */
public final class SubmissionRecordRules {

    private SubmissionRecordRules() {}

    public static final Set<String> METHODS = Set.of("PORTAL", "EMAIL", "HAND_DELIVERY", "COURIER", "OTHER");
    public static final String SUBMITTED = "SUBMITTED";
    public static final String RECEIPT_CONFIRMED = "RECEIPT_CONFIRMED";
    public static final String FAILED = "FAILED";
    public static final String SUPERSEDED = "SUPERSEDED";

    /** A clock that runs a little fast should not make a just-now submission look like it is in the future. */
    private static final long FUTURE_TOLERANCE_SECONDS = 300;
    public static final int MIN_FAILURE_REASON = 5;
    public static final long MAX_RECEIPT_BYTES = 10L * 1024 * 1024;
    private static final Set<String> RECEIPT_TYPES = Set.of("application/pdf", "image/png", "image/jpeg");

    /** What is wrong with a new record, in words; null when it is fine. */
    public static String problemWithNewRecord(String method, String destination, Instant submittedAt, Instant now) {
        if (method == null || !METHODS.contains(method)) return "Choose how the tender was submitted: portal, email, hand delivery, courier or other.";
        if (destination == null || destination.isBlank()) return "Say where it was submitted (the portal, the email address or the delivery address).";
        if (destination.trim().length() > 300) return "The destination is too long (300 characters at most).";
        if (submittedAt == null) return "Say when it was submitted.";
        if (submittedAt.isAfter(now.plusSeconds(FUTURE_TOLERANCE_SECONDS))) return "The submission time is in the future.";
        return null;
    }

    /** Whether a new record may be added given the status of the existing ones: a confirmed receipt means the bid is already in. */
    public static boolean mayRecordAnother(java.util.Collection<String> existingStatuses) {
        return !existingStatuses.contains(RECEIPT_CONFIRMED);
    }

    /** Only a record still waiting for proof can be confirmed or marked failed. */
    public static boolean awaitingProof(String status) {
        return SUBMITTED.equals(status);
    }

    /** What is wrong with a receipt file, in words; null when it is acceptable. */
    public static String problemWithReceipt(String contentType, long sizeBytes) {
        if (sizeBytes <= 0) return "The receipt file is empty.";
        if (sizeBytes > MAX_RECEIPT_BYTES) return "The receipt file is larger than 10 MB.";
        String type = contentType == null ? "" : contentType.toLowerCase(java.util.Locale.ROOT).split(";")[0].trim();
        if (!RECEIPT_TYPES.contains(type)) return "The receipt must be a PDF, PNG or JPEG file.";
        return null;
    }

    public static boolean hasFailureReason(String reason) {
        return reason != null && reason.trim().length() >= MIN_FAILURE_REASON;
    }
}
