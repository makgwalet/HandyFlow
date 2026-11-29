package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The optional balance column of a statement file: the bank's own balance after each line. After the lines are in, the
 * books' running balance for the line is compared with it, which shows a missing, doubled or wrong line the moment the file
 * is imported instead of at month end. Pure.
 */
public final class BankStatementRules {

    /** How many differences are listed in full; the rest are counted. */
    public static final int MAX_LISTED = 10;

    private BankStatementRules() {}

    /** A balance cell: the amount, none when blank, or why it cannot be read. */
    public record Cell(BigDecimal value, String problem) {
        public static Cell none() { return new Cell(null, null); }
    }

    /** Reads "1234.56", "R 1234.56", "-50.00". Blank is no balance. More than two decimals, or not a number, is a problem. */
    public static Cell parseBalance(String text) {
        if (text == null || text.isBlank()) return Cell.none();
        String cleaned = text.trim().replace("R", "").replace(" ", "");
        BigDecimal value;
        try {
            value = new BigDecimal(cleaned);
        } catch (NumberFormatException e) {
            return new Cell(null, "the balance \"" + text.trim() + "\" is not a number");
        }
        if (value.stripTrailingZeros().scale() > 2) return new Cell(null, "the balance has more than 2 decimal places");
        if (value.stripTrailingZeros().precision() - value.stripTrailingZeros().scale() > 13) return new Cell(null, "the balance is too large");
        return new Cell(value, null);
    }

    /** Null when the statement's balance and the books' balance agree to the cent, otherwise what differs. */
    public static String mismatch(int row, BigDecimal statement, BigDecimal books) {
        if (statement == null || books == null || statement.compareTo(books) == 0) return null;
        BigDecimal diff = statement.subtract(books);
        return "Row " + row + ": the statement says the balance is " + statement.toPlainString() + " but the books have "
                + books.toPlainString() + " after this line (the statement is " + diff.abs().toPlainString()
                + (diff.signum() > 0 ? " higher" : " lower") + ")";
    }

    /** The differences to show: the first {@link #MAX_LISTED}, then a count of the rest. */
    public static List<String> listed(List<String> differences) {
        if (differences.size() <= MAX_LISTED) return List.copyOf(differences);
        List<String> out = new ArrayList<>(differences.subList(0, MAX_LISTED));
        out.add("and " + (differences.size() - MAX_LISTED) + " more lines where the balance differs");
        return out;
    }
    /** One imported line that carried the bank's balance: its row in the file, its signed amount (in positive) and the balance after it. */
    public record ChainRow(int row, BigDecimal signedAmount, BigDecimal balance) {}

    /**
     * Each line's balance should be the previous line's balance plus its own amount. Bank files list oldest first or newest
     * first, so both directions are tried and the one with fewer gaps is reported. A gap usually means missing lines, or a file
     * that overlaps an earlier import. Never rejects anything: the import goes ahead and the person is told.
     */
    public static List<String> continuityBreaks(List<ChainRow> rows) {
        if (rows.size() < 2) return List.of();
        List<String> forward = breaks(rows, false), backward = breaks(rows, true);
        return backward.size() < forward.size() ? backward : forward;
    }

    private static List<String> breaks(List<ChainRow> rows, boolean newestFirst) {
        List<String> out = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            ChainRow earlier = newestFirst ? rows.get(i) : rows.get(i - 1);
            ChainRow later = newestFirst ? rows.get(i - 1) : rows.get(i);
            BigDecimal expected = earlier.balance().add(later.signedAmount());
            if (expected.compareTo(later.balance()) != 0)
                out.add("Row " + later.row() + ": the balance after this line is " + later.balance().toPlainString() + " but the line before it ended at "
                        + earlier.balance().toPlainString() + " and this line is " + later.signedAmount().toPlainString() + ", which makes "
                        + expected.toPlainString() + ". A line may be missing, or the file overlaps an earlier import");
        }
        return out;
    }

    /** What the statement says the balance is: the bank's own figure when the import carried one, otherwise the books' running balance. */
    public static BigDecimal statementBalance(BigDecimal bankBalance, BigDecimal booksBalanceAfter) {
        if (bankBalance != null) return bankBalance;
        return booksBalanceAfter == null ? BigDecimal.ZERO : booksBalanceAfter;
    }
}
