package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;

/**
 * When an invoice may be voided. A void takes the whole invoice back as if it had not been issued, so it is only
 * allowed while nothing has happened to it: no payment, credit note or write-off, and none waiting for approval.
 * After that the invoice is corrected with a credit note, which keeps a record of each step.
 */
public final class VoidRules {

    private VoidRules() {}

    public static final int MAX_REASON = 500;

    /** The reason, trimmed to one clean line; throws when it is missing, too short or too long. */
    public static String cleanReason(String raw) {
        String r = raw == null ? "" : raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        if (r.length() < 3) throw new IllegalArgumentException("Give a reason for voiding this invoice.");
        if (r.length() > MAX_REASON) throw new IllegalArgumentException("The reason is too long (500 characters at most).");
        return r;
    }

    /** Why the invoice cannot be voided, or null when it can. */
    public static String problem(String status, BigDecimal amountPaid, BigDecimal credited, BigDecimal writtenOff,
                                 boolean pendingCreditNote, boolean pendingWriteOff) {
        switch (status) {
            case "DRAFT", "ISSUED", "OVERDUE" -> { /* may be voided, subject to the checks below */ }
            case "CANCELLED" -> { return "This invoice has already been voided."; }
            case "WRITTEN_OFF" -> { return "A written-off invoice cannot be voided. Reverse the write-off first, if it was a mistake."; }
            default -> { return "An invoice that has been paid, even in part, cannot be voided. Issue a credit note instead."; }
        }
        if (positive(amountPaid)) return "This invoice has a payment on it. Issue a credit note instead of voiding it.";
        if (positive(credited)) return "This invoice already has a credit note on it. Credit the rest instead of voiding it.";
        if (positive(writtenOff)) return "This invoice has a write-off on it, so it cannot be voided.";
        if (pendingCreditNote) return "A credit note for this invoice is waiting for approval. Decide it first.";
        if (pendingWriteOff) return "A write-off for this invoice is waiting for approval. Decide it first.";
        return null;
    }

    /** A draft was never posted to the ledger, so voiding it needs no reversal. */
    public static boolean needsLedgerReversal(String status) {
        return !"DRAFT".equals(status);
    }

    private static boolean positive(BigDecimal v) { return v != null && v.signum() > 0; }
}
