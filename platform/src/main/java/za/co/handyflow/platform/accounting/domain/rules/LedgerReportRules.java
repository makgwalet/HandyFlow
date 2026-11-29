package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The general ledger of one account: what was brought forward, each posting with the balance after it, and what is carried
 * forward (audit section 5: "no general ledger / account transactions report"). Balances are debit minus credit. Pure.
 */
public final class LedgerReportRules {

    /** More lines than this are refused: ask for a shorter period. */
    public static final int MAX_LINES = 5000;

    private LedgerReportRules() {}

    public record Line(UUID entryId, String entryNumber, LocalDate date, String description, String lineDescription,
                       BigDecimal debit, BigDecimal credit) {}

    public record Row(Line line, BigDecimal balance) {}

    public record Result(BigDecimal broughtForward, List<Row> rows, BigDecimal totalDebit, BigDecimal totalCredit, BigDecimal closing) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    public static String problem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Choose the dates of the report";
        if (from.isAfter(to)) return "The report must start on or before the day it ends";
        return null;
    }

    public static final String TRANSFER_TEXT = "Transferred to retained earnings";

    /** The lines in the order given (the database orders by date and entry number), each with the running balance. */
    public static Result build(BigDecimal broughtForward, List<Line> lines) {
        return build(broughtForward, lines, List.of());
    }

    /**
     * Where a profit-and-loss account starts again from nothing: each financial year end that falls inside the report and
     * before its last day (a year that ends on the last day is still the year being reported). Oldest first.
     */
    public static List<LocalDate> yearEndsWithin(LocalDate from, LocalDate to, int startMonth) {
        List<LocalDate> out = new ArrayList<>();
        LocalDate end = FinancialYearRules.endOf(FinancialYearRules.startOf(from, startMonth));
        while (end.isBefore(to)) {
            out.add(end);
            end = FinancialYearRules.endOf(FinancialYearRules.startOf(end.plusDays(1), startMonth));
        }
        return out;
    }

    /**
     * Like {@link #build(BigDecimal, List)}, but at each year end the running balance is moved to retained earnings: a row
     * "Transferred to retained earnings" brings it back to zero and the next year starts from nothing. No journal is posted
     * for this (the Balance Sheet does the same in the report), so the transfer rows are left out of the debit and credit totals.
     */
    public static Result build(BigDecimal broughtForward, List<Line> lines, List<LocalDate> yearEnds) {
        BigDecimal running = nz(broughtForward), debit = BigDecimal.ZERO, credit = BigDecimal.ZERO;
        List<Row> rows = new ArrayList<>();
        int next = 0;
        for (Line l : lines) {
            while (next < yearEnds.size() && l.date() != null && l.date().isAfter(yearEnds.get(next))) {
                running = transfer(rows, yearEnds.get(next++), running);
            }
            running = running.add(nz(l.debit())).subtract(nz(l.credit()));
            debit = debit.add(nz(l.debit()));
            credit = credit.add(nz(l.credit()));
            rows.add(new Row(l, running));
        }
        while (next < yearEnds.size()) running = transfer(rows, yearEnds.get(next++), running);
        return new Result(nz(broughtForward), rows, debit, credit, running);
    }

    /** Adds the transfer row (when there is anything to move) and returns the balance after it: zero. */
    private static BigDecimal transfer(List<Row> rows, LocalDate yearEnd, BigDecimal running) {
        if (running.signum() == 0) return running;
        BigDecimal d = running.signum() < 0 ? running.negate() : BigDecimal.ZERO;
        BigDecimal c = running.signum() > 0 ? running : BigDecimal.ZERO;
        rows.add(new Row(new Line(null, null, yearEnd, TRANSFER_TEXT, null, d, c), BigDecimal.ZERO));
        return BigDecimal.ZERO;
    }

    /** True for the rows {@link #build(BigDecimal, List, List)} adds at a year end. */
    public static boolean isTransfer(Line l) { return l.entryId() == null && TRANSFER_TEXT.equals(l.description()); }
}
