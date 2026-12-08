package za.co.handyflow.platform.accountant.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What a manual journal must look like before it is saved. */
public final class JournalRules {

    private JournalRules() {}

    public static final Set<String> TYPES = Set.of("STANDARD", "ADJUSTING", "REVERSING", "OPENING", "CLOSING", "VAT");

    public record Line(UUID accountId, BigDecimal debit, BigDecimal credit) {}

    /** A message for the user, or null when the journal is fine. {@code ownAccounts} are the accounts of this client. */
    public static String problem(String type, LocalDate journalDate, int periodYear, int periodMonth, List<Line> lines, Set<UUID> ownAccounts) {
        if (type == null || !TYPES.contains(type)) return "Journal type must be one of " + String.join(", ", TYPES.stream().sorted().toList());
        if (journalDate == null) return "Give the journal a date";
        if (journalDate.getYear() != periodYear || journalDate.getMonthValue() != periodMonth)
            return "The journal date " + journalDate + " is not in period " + periodMonth + "/" + periodYear;
        if (lines == null || lines.size() < 2) return "A journal needs at least two lines";
        BigDecimal debits = BigDecimal.ZERO, credits = BigDecimal.ZERO;
        int n = 0;
        for (Line l : lines) {
            n++;
            BigDecimal d = l.debit() == null ? BigDecimal.ZERO : l.debit();
            BigDecimal c = l.credit() == null ? BigDecimal.ZERO : l.credit();
            if (d.signum() < 0 || c.signum() < 0) return "Line " + n + ": amounts cannot be negative";
            if (d.signum() > 0 && c.signum() > 0) return "Line " + n + ": use either a debit or a credit, not both";
            if (d.signum() == 0 && c.signum() == 0) return "Line " + n + ": enter a debit or a credit amount";
            if (d.scale() > 2 && d.stripTrailingZeros().scale() > 2 || c.scale() > 2 && c.stripTrailingZeros().scale() > 2)
                return "Line " + n + ": amounts can have at most 2 decimals";
            if (l.accountId() == null || !ownAccounts.contains(l.accountId())) return "Line " + n + ": that account is not in this client's chart of accounts";
            debits = debits.add(d);
            credits = credits.add(c);
        }
        if (debits.compareTo(credits) != 0) return "Journal is not balanced: debits R" + debits + " ≠ credits R" + credits;
        return null;
    }
}
