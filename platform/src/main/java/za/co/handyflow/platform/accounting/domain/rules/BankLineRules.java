package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a bank statement line must look like, the running balance down the statement, and when a wrongly imported line
 * may be deleted (audit section 2: bank {@code addTransaction} validation, date-ordered {@code balanceAfter}, and
 * finding 1.7's "no way to delete a wrongly imported statement line").
 *
 * <p>Pure: no database, no clock. The same ordering is used by the database update in {@code BankBalances}: by date,
 * then by the order the lines were entered.</p>
 */
public final class BankLineRules {

    public static final String CREDIT = "CREDIT";
    public static final String DEBIT = "DEBIT";
    /** NUMERIC(15,2): thirteen digits before the decimal point. */
    private static final int MAX_WHOLE_DIGITS = 13;

    private BankLineRules() {}

    /** One statement line for the running balance. {@code order} is the entry order: it breaks ties inside a date. */
    public record Line(UUID id, LocalDate date, long order, String type, BigDecimal amount) {}

    /** "CREDIT" or "DEBIT" whatever the case or spacing, or null when it is neither (never a silent debit). */
    public static String normaliseType(String type) {
        if (type == null) return null;
        String t = type.trim().toUpperCase(java.util.Locale.ROOT);
        return CREDIT.equals(t) || DEBIT.equals(t) ? t : null;
    }

    /** The reason a line cannot be added, or null when it can. */
    public static String addProblem(String type, BigDecimal amount) {
        if (normaliseType(type) == null)
            return "The transaction type must be CREDIT (money in) or DEBIT (money out)";
        return amountProblem(amount);
    }

    /** The amount is the size of the line, always more than zero, in whole cents. Money in or out comes from the type. */
    public static String amountProblem(BigDecimal amount) {
        if (amount == null) return "Enter the amount";
        if (amount.signum() <= 0) return "Transaction amount must be more than zero";
        BigDecimal plain = amount.stripTrailingZeros();
        if (plain.scale() > 2) return "Amounts are in rand and cents: use at most 2 decimal places";
        if (plain.precision() - plain.scale() > MAX_WHOLE_DIGITS) return "That amount is too large";
        return null;
    }

    /** Money in is positive, money out is negative. */
    public static BigDecimal signed(String type, BigDecimal amount) {
        return CREDIT.equals(normaliseType(type)) ? amount : amount.negate();
    }

    /**
     * The balance after each line: the opening balance plus every line up to and including it, in date order, and in
     * entry order inside a date. A line entered late for an earlier date therefore sits where the bank put it, and no
     * later balance is wrong.
     */
    public static Map<UUID, BigDecimal> runningBalances(BigDecimal opening, List<Line> lines) {
        List<Line> sorted = new ArrayList<>(lines);
        sorted.sort(Comparator.comparing(Line::date).thenComparingLong(Line::order));
        Map<UUID, BigDecimal> out = new LinkedHashMap<>();
        BigDecimal running = opening == null ? BigDecimal.ZERO : opening;
        for (Line l : sorted) {
            running = running.add(signed(l.type(), l.amount()));
            out.put(l.id(), running);
        }
        return out;
    }

    /** The balance after the last line: the opening balance plus the net of all lines. */
    public static BigDecimal closing(BigDecimal opening, List<Line> lines) {
        BigDecimal running = opening == null ? BigDecimal.ZERO : opening;
        for (Line l : lines) running = running.add(signed(l.type(), l.amount()));
        return running;
    }

    /**
     * Why a statement line cannot be deleted, or null when it can. A line that is matched to a journal stays: matching
     * is undone first (or the journal that booked it is reversed). A line in a signed-off period stays too.
     */
    public static String deleteProblem(boolean reconciled, String reconcileKind, boolean linkedJournalReversed,
                                       LocalDate transactionDate, LocalDate signedOffThrough) {
        if (signedOffThrough != null && transactionDate != null && !transactionDate.isAfter(signedOffThrough))
            return "This statement line falls in a period that is already signed off (through " + signedOffThrough
                    + "). Reopen the reconciliation first";
        if (!reconciled || linkedJournalReversed) return null;
        if ("MATCHED".equals(reconcileKind))
            return "This statement line is matched to a journal. Un-match it first, then delete it";
        return "This statement line was matched by creating a journal for it. Reverse that journal first, then delete the line";
    }
}
