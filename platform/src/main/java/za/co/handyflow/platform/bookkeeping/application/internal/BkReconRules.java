package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;

/** Pure rules for a bank reconciliation record (Bookkeeping BK-10, audit B13). No framework. */
public final class BkReconRules {

    private BkReconRules() {}

    public static final int MIN_NOTE = 10;

    private static BigDecimal n(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** opening + money in - money out - closing. Zero when the imported lines account for the whole statement. */
    public static BigDecimal statementDifference(BigDecimal opening, BigDecimal closing, BigDecimal in, BigDecimal out) {
        return n(opening).add(n(in)).subtract(n(out)).subtract(n(closing));
    }

    /** What the books hold on the bank's ledger account less what the statement says; null when the account is not linked. */
    public static BigDecimal bookDifference(BigDecimal bookBalance, BigDecimal closing) {
        return bookBalance == null ? null : bookBalance.subtract(n(closing));
    }

    public static boolean isClean(BigDecimal statementDifference, BigDecimal bookDifference, long unreconciled) {
        return statementDifference.signum() == 0 && (bookDifference == null || bookDifference.signum() == 0) && unreconciled == 0;
    }

    /** Null when the record may be signed. A clean reconciliation needs no note; anything open needs a reason. */
    public static String signProblem(BigDecimal statementDifference, BigDecimal bookDifference, long unreconciled, String note) {
        if (isClean(statementDifference, bookDifference, unreconciled)) return null;
        if (note == null || note.trim().length() < MIN_NOTE) {
            return "This reconciliation has differences or open lines. Say why you are signing it off anyway (at least " + MIN_NOTE + " characters).";
        }
        return null;
    }

    public static String problemWithMonth(int year, int month) {
        if (month < 1 || month > 12 || year < 2000 || year > 2100) return "Choose a valid month.";
        return null;
    }
}
