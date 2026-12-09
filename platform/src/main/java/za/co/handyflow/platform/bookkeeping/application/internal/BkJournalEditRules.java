package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.util.List;

/**
 * What may be changed on a draft journal. Pure. Only a draft that no bank line points at can be edited; a posted journal is reversed and entered again.
 * The lines must be at least two, each a plain positive debit or credit with at most two decimals, and the debits must equal the credits exactly.
 */
public final class BkJournalEditRules {
    private BkJournalEditRules() {}

    public record Line(BigDecimal debit, BigDecimal credit) {}

    public static String statusProblem(String status, int linkedBankLines) {
        if (!"DRAFT".equals(status)) return "Only a draft can be edited. Reverse a posted journal and enter the correct one.";
        if (linkedBankLines > 0) return "A line of this draft is matched to a bank line, so it cannot be edited. Undo the match first.";
        return null;
    }

    private static BigDecimal n(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** The per-line amount checks alone (used when a journal is first created, where the other checks already exist). */
    public static String amountProblem(BigDecimal debit, BigDecimal credit) {
        BigDecimal d = n(debit), c = n(credit);
        if (d.signum() < 0 || c.signum() < 0) return "Amounts cannot be negative. Put a reduction on the other side instead.";
        if (d.stripTrailingZeros().scale() > 2 || c.stripTrailingZeros().scale() > 2) return "Amounts can have at most two decimals.";
        return null;
    }

    public static String linesProblem(List<Line> lines) {
        if (lines == null || lines.size() < 2) return "A journal needs at least two lines.";
        BigDecimal debits = BigDecimal.ZERO, credits = BigDecimal.ZERO;
        for (Line l : lines) {
            BigDecimal d = n(l.debit()), c = n(l.credit());
            if (d.signum() < 0 || c.signum() < 0) return "Amounts cannot be negative. Put a reduction on the other side instead.";
            if (d.signum() != 0 && c.signum() != 0) return "A line cannot have both a debit and a credit.";
            if (d.signum() == 0 && c.signum() == 0) return "Every line needs a debit or a credit amount.";
            if (d.stripTrailingZeros().scale() > 2 || c.stripTrailingZeros().scale() > 2) return "Amounts can have at most two decimals.";
            debits = debits.add(d);
            credits = credits.add(c);
        }
        if (debits.compareTo(credits) != 0) return "Debits (" + debits.toPlainString() + ") and credits (" + credits.toPlainString() + ") must be equal.";
        return null;
    }
}
