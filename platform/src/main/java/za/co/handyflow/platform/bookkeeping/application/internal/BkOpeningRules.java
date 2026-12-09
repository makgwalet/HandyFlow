package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.util.*;

/** Opening balances from a client's trial balance (take-on). Pure checks; the journal itself is made by the journal service. */
public final class BkOpeningRules {
    private BkOpeningRules() {}

    public static final String REFERENCE = "OPENING BALANCES";

    public record Row(String code, BigDecimal debit, BigDecimal credit) {}
    public record Line(String code, BigDecimal debit, BigDecimal credit) {}
    public record Result(List<Line> lines, BigDecimal totalDebit, BigDecimal totalCredit, BigDecimal difference, int zeroRowsSkipped, List<String> problems) {
        /** Ready to become a journal: something to post, nothing wrong, and debits equal credits. */
        public boolean ready() { return problems.isEmpty() && !lines.isEmpty() && difference.signum() == 0; }
    }

    private static BigDecimal amt(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /**
     * Checks the rows against the client's account codes. Nothing is adjusted or balanced for the person: an unbalanced trial balance is reported with the
     * difference and is not ready. Zero rows are skipped and counted; a code may appear once.
     */
    public static Result check(List<Row> rows, Set<String> knownCodes) {
        List<String> problems = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        BigDecimal td = BigDecimal.ZERO, tc = BigDecimal.ZERO;
        int zero = 0, n = 0;
        for (Row r : rows == null ? List.<Row>of() : rows) {
            n++;
            String code = r.code() == null ? "" : r.code().trim();
            BigDecimal d = amt(r.debit()), c = amt(r.credit());
            if (code.isEmpty()) { problems.add("Row " + n + ": no account code."); continue; }
            if (d.signum() < 0 || c.signum() < 0) { problems.add("Row " + n + " (" + code + "): amounts cannot be negative. Put a credit balance in the credit column."); continue; }
            if (d.scale() > 2 && d.stripTrailingZeros().scale() > 2 || c.scale() > 2 && c.stripTrailingZeros().scale() > 2) { problems.add("Row " + n + " (" + code + "): amounts have more than two decimals."); continue; }
            if (d.signum() != 0 && c.signum() != 0) { problems.add("Row " + n + " (" + code + "): has both a debit and a credit. Give the net balance in one column."); continue; }
            if (d.signum() == 0 && c.signum() == 0) { zero++; continue; }
            if (!knownCodes.contains(code)) { problems.add("Row " + n + ": no account with code " + code + " on this client's chart."); continue; }
            if (!seen.add(code)) { problems.add("Row " + n + ": account " + code + " appears more than once."); continue; }
            d = d.setScale(2, java.math.RoundingMode.HALF_UP);
            c = c.setScale(2, java.math.RoundingMode.HALF_UP);
            lines.add(new Line(code, d, c));
            td = td.add(d);
            tc = tc.add(c);
        }
        BigDecimal diff = td.subtract(tc);
        if (problems.isEmpty() && lines.isEmpty()) problems.add("There is nothing to post: every row is zero or there are no rows.");
        if (problems.isEmpty() && diff.signum() != 0) problems.add("The trial balance does not balance: debits " + td.toPlainString() + ", credits " + tc.toPlainString() + ", difference " + diff.toPlainString() + ".");
        return new Result(lines, td, tc, diff, zero, problems);
    }
}
