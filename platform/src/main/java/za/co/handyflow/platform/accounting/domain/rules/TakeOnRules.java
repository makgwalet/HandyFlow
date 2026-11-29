package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Loading the opening balances of a business that already traded (audit finding 1.5): one balanced journal dated the
 * go-live day. Pure.
 */
public final class TakeOnRules {

    private TakeOnRules() {}

    public record Line(UUID accountId, BigDecimal debit, BigDecimal credit) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static boolean tooFine(BigDecimal v) { return v.signum() != 0 && v.stripTrailingZeros().scale() > 2; }

    /**
     * @param earliestJournalDate the date of the earliest journal already in the books, or null when there is none
     * @param lockedThrough       the date the books are closed through, or null
     * @return what is wrong, in words for the person, or null when the take-on can go ahead
     */
    public static String problem(LocalDate goLive, LocalDate today, List<Line> lines, Set<UUID> usableAccounts,
                                 boolean alreadyDone, LocalDate earliestJournalDate, LocalDate lockedThrough) {
        if (alreadyDone)
            return "Opening balances have already been loaded. Reverse that journal in Journal Entries before loading them again";
        if (goLive == null) return "Choose the go-live date: the day the opening balances are as at";
        if (goLive.isAfter(today)) return "The go-live date cannot be in the future";
        if (lockedThrough != null && !goLive.isAfter(lockedThrough))
            return "The books are closed through " + lockedThrough + ". Choose a later go-live date or reopen the period";
        if (earliestJournalDate != null && earliestJournalDate.isBefore(goLive))
            return "There are already journals dated before the go-live date (the earliest is " + earliestJournalDate
                    + "). Opening balances would count that activity twice. Choose a date on or before it";
        if (lines == null || lines.isEmpty()) return "Enter at least one opening balance";

        Set<UUID> seen = new HashSet<>();
        BigDecimal debits = BigDecimal.ZERO, credits = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            int n = i + 1;
            BigDecimal d = nz(l.debit()), c = nz(l.credit());
            if (l.accountId() == null) return "Line " + n + " has no account";
            if (!usableAccounts.contains(l.accountId()))
                return "Line " + n + " is on an account that does not exist, is not active, or is not in your chart of accounts";
            if (!seen.add(l.accountId())) return "Line " + n + " repeats an account already listed. Use one line per account";
            if (d.signum() < 0 || c.signum() < 0) return "Line " + n + " has a negative amount. Put it on the other side instead";
            if (d.signum() > 0 && c.signum() > 0) return "Line " + n + " has both a debit and a credit. Use one or the other";
            if (d.signum() == 0 && c.signum() == 0) return "Line " + n + " has no amount";
            if (tooFine(d) || tooFine(c)) return "Line " + n + " has more than two decimal places";
            debits = debits.add(d);
            credits = credits.add(c);
        }
        if (debits.compareTo(credits) != 0)
            return "The opening balances do not balance: debits " + debits.toPlainString() + ", credits " + credits.toPlainString()
                    + " (difference " + debits.subtract(credits).abs().toPlainString() + ")";
        return null;
    }
}
