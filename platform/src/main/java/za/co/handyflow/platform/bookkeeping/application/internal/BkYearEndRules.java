package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Financial year end. Pure rules. The closing journal moves each revenue and expense account's balance for the year to retained earnings and nothing else:
 * it does not calculate tax, make adjustments such as depreciation or accruals, or produce statements.
 */
public final class BkYearEndRules {
    private BkYearEndRules() {}

    public static final String REFERENCE_PREFIX = "YEAR END CLOSE";

    public record Range(LocalDate from, LocalDate to) {}

    /** The twelve months ending with {@code endMonth} of {@code endYear}. */
    public static Range range(int endMonth, int endYear) {
        YearMonth end = YearMonth.of(endYear, endMonth);
        return new Range(end.minusMonths(11).atDay(1), end.atEndOfMonth());
    }

    /** The year that ends in {@code endMonth} and is the most recent to have ended or to be ending this month. */
    public static int defaultEndYear(int endMonth, LocalDate today) {
        return YearMonth.of(today.getYear(), endMonth).compareTo(YearMonth.from(today)) <= 0 ? today.getYear() : today.getYear() - 1;
    }

    public static String reference(int endYear) { return REFERENCE_PREFIX + " FY" + endYear; }

    /** net = debits less credits for the year, on a revenue or expense account. */
    public record Balance(UUID accountId, String code, String name, String type, BigDecimal net) {}
    public record Line(UUID accountId, String description, BigDecimal debit, BigDecimal credit) {}
    public record Closing(List<Line> lines, BigDecimal revenue, BigDecimal expenses, BigDecimal netProfit) {}

    /**
     * One line per account with a balance, putting it back to nil, and a line to retained earnings for the profit (credit) or loss (debit). The lines always balance.
     * Revenue is shown as credits less debits and expenses as debits less credits, so both read as positive amounts.
     */
    public static Closing closing(List<Balance> balances, UUID retainedEarningsId) {
        List<Line> lines = new ArrayList<>();
        BigDecimal revenue = BigDecimal.ZERO, expenses = BigDecimal.ZERO, sumNet = BigDecimal.ZERO;
        for (Balance b : balances) {
            BigDecimal net = b.net().setScale(2, java.math.RoundingMode.HALF_UP);
            if (net.signum() == 0) continue;
            if ("REVENUE".equals(b.type())) revenue = revenue.add(net.negate());
            else if ("EXPENSE".equals(b.type())) expenses = expenses.add(net);
            else continue;
            sumNet = sumNet.add(net);
            String d = "Close " + b.code() + " " + b.name() + " to retained earnings";
            lines.add(net.signum() > 0 ? new Line(b.accountId(), d, null, net) : new Line(b.accountId(), d, net.negate(), null));
        }
        BigDecimal profit = sumNet.negate();
        if (profit.signum() > 0) lines.add(new Line(retainedEarningsId, "Net profit for the year to retained earnings", null, profit));
        else if (profit.signum() < 0) lines.add(new Line(retainedEarningsId, "Net loss for the year to retained earnings", profit.negate(), null));
        return new Closing(lines, revenue, expenses, profit);
    }

    /** Why the closing journal cannot be drafted yet, or null. */
    public static String problem(boolean yearEndSet, boolean finalMonthOpen, boolean closingExists, boolean anyMovement, boolean retainedEarningsFound, String retainedEarningsCode) {
        if (!yearEndSet) return "Set this client's financial year end month first.";
        if (closingExists) return "A closing journal for this year has already been drafted or posted.";
        if (!retainedEarningsFound) return "This client has no retained earnings account " + retainedEarningsCode + ". Add it to the chart first.";
        if (!finalMonthOpen) return "The last month of the year is closed. The closing journal goes in that month, so reopen it first.";
        if (!anyMovement) return "There is no revenue or expense in this year to close.";
        return null;
    }

    public record Counts(int draftJournals, int unreconciledBankLines, int openEarlierMonths) {}

    /** Things worth settling first. These warn; they do not stop a draft being made. */
    public static List<String> warnings(Counts c) {
        List<String> w = new ArrayList<>();
        if (c.draftJournals() > 0) w.add(c.draftJournals() + " draft " + (c.draftJournals() == 1 ? "journal" : "journals") + " in this year " + (c.draftJournals() == 1 ? "is" : "are") + " not posted, so " + (c.draftJournals() == 1 ? "it is" : "they are") + " left out of the figures.");
        if (c.unreconciledBankLines() > 0) w.add(c.unreconciledBankLines() + " bank " + (c.unreconciledBankLines() == 1 ? "line" : "lines") + " in this year " + (c.unreconciledBankLines() == 1 ? "is" : "are") + " not categorised yet.");
        if (c.openEarlierMonths() > 0) w.add(c.openEarlierMonths() + " earlier " + (c.openEarlierMonths() == 1 ? "month" : "months") + " in this year " + (c.openEarlierMonths() == 1 ? "is" : "are") + " still open.");
        return w;
    }
}
