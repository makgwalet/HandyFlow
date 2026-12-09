package za.co.handyflow.platform.bookkeeping.application.internal;

import java.time.LocalDate;

/** Pure rules for reversing a posted journal. The first problem found is returned in plain words, or null when the reversal may go ahead. */
public final class BkReversalRules {
    private BkReversalRules() {}

    public static final int MIN_REASON = 10;

    public record Check(String status, boolean isReversal, boolean alreadyReversed, int linkedBankLines, String reason,
                        LocalDate originalDate, LocalDate reversalDate, boolean reversalPeriodOpen) {}

    public static String problem(Check c) {
        if (!"POSTED".equals(c.status())) return "Only a posted journal can be reversed. A draft journal can simply be deleted.";
        if (c.isReversal()) return "This journal is itself a reversal, so it cannot be reversed again. Post a new journal instead.";
        if (c.alreadyReversed()) return "This journal has already been reversed.";
        if (c.linkedBankLines() > 0) return "A bank line is matched to this journal. Unmatch the bank line first, then reverse the journal.";
        if (c.reason() == null || c.reason().trim().length() < MIN_REASON) return "Say why this journal is being reversed (at least " + MIN_REASON + " characters).";
        if (c.reversalDate() == null) return "Give the date of the reversal.";
        if (c.originalDate() != null && c.reversalDate().isBefore(c.originalDate())) return "The reversal cannot be dated before the journal it reverses (" + c.originalDate() + ").";
        if (!c.reversalPeriodOpen()) return "The month of the reversal date is closed. Choose a date in an open month.";
        return null;
    }
}
