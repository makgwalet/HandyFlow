package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/** What counts as evidence of a SARS filing, and what is missing. */
public final class SarsEvidenceRules {
    private SarsEvidenceRules() {}

    public static final String ACKNOWLEDGEMENT = "ACKNOWLEDGEMENT";
    public static final String PROOF_OF_PAYMENT = "PROOF_OF_PAYMENT";
    public static final String OTHER = "OTHER";
    public static final Set<String> FILE_KINDS = Set.of(ACKNOWLEDGEMENT, PROOF_OF_PAYMENT, OTHER);
    public static final Set<String> OUTCOMES = Set.of("NONE", "ACCEPTED", "QUERIED", "PENALTY");
    public static final Set<String> CONTENT_TYPES = Set.of("application/pdf", "image/png", "image/jpeg");
    /** Spring's default multipart limit; no custom setting exists. */
    public static final long MAX_FILE_BYTES = 1_048_576L;
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    public static final String PENDING = "PENDING";
    public static final String OVERDUE = "OVERDUE";
    public static final String FILED = "FILED";

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** The state shown for a filing: FILED, OVERDUE (past due and not filed) or PENDING. */
    public static String state(boolean filed, LocalDate due, LocalDate today) {
        if (filed) return FILED;
        return due != null && due.isBefore(today) ? OVERDUE : PENDING;
    }

    /** A filed return with no SARS acknowledgement uploaded. */
    public static boolean missingAcknowledgement(boolean filed, boolean hasAcknowledgement) { return filed && !hasAcknowledgement; }

    /** Filed after the due date. */
    public static boolean late(boolean filed, LocalDate filedOn, LocalDate due) {
        return filed && filedOn != null && due != null && filedOn.isAfter(due);
    }

    public static String filingProblem(String reference, LocalDate filedOn, LocalDate today) {
        if (blank(reference) || reference.trim().length() < 3) return "Enter the eFiling reference.";
        if (reference.trim().length() > 60) return "The reference is at most 60 characters.";
        if (filedOn == null) return "Say which day it was filed.";
        if (filedOn.isAfter(today)) return "The filing day cannot be in the future.";
        return null;
    }

    public static String paymentProblem(BigDecimal amount, LocalDate paidOn, String reference, LocalDate today) {
        if (amount == null || amount.signum() <= 0) return "The amount paid must be more than zero.";
        if (amount.scale() > 2) return "The amount can have at most two decimals.";
        if (amount.compareTo(MAX_AMOUNT) > 0) return "The amount is too large. Check it.";
        if (paidOn == null) return "Say which day it was paid.";
        if (paidOn.isAfter(today)) return "The payment day cannot be in the future.";
        if (blank(reference) || reference.trim().length() < 3) return "Enter the payment reference.";
        if (reference.trim().length() > 60) return "The reference is at most 60 characters.";
        return null;
    }

    public static String outcomeProblem(String outcome, String note) {
        if (outcome == null || !OUTCOMES.contains(outcome)) return "The outcome must be NONE, ACCEPTED, QUERIED or PENALTY.";
        boolean needsNote = "QUERIED".equals(outcome) || "PENALTY".equals(outcome);
        if (needsNote && (blank(note) || note.trim().length() < 5)) return "Say what SARS queried or charged.";
        if (!blank(note) && note.trim().length() > 500) return "The note is at most 500 characters.";
        return null;
    }

    public static String fileProblem(String kind, String name, String contentType, long size) {
        if (kind == null || !FILE_KINDS.contains(kind)) return "Say what the file is: acknowledgement, proof of payment or other.";
        if (blank(name) || name.length() > 255) return "The file needs a name of at most 255 characters.";
        if (size <= 0) return "The file is empty.";
        if (size > MAX_FILE_BYTES) return "The file is larger than 1 MB.";
        if (contentType == null || !CONTENT_TYPES.contains(contentType.toLowerCase())) return "Upload a PDF, PNG or JPEG file.";
        return null;
    }

    /** A filing worth listing: due not long ago or soon. Older filed ones with their evidence drop off. */
    public static boolean listed(LocalDate due, String state, LocalDate today, int pastDays, int aheadDays) {
        if (due == null) return false;
        if (!FILED.equals(state)) return !due.isAfter(today.plusDays(aheadDays));
        return !due.isBefore(today.minusDays(pastDays)) && !due.isAfter(today.plusDays(aheadDays));
    }
}
