package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Builds the collection file a person loads into the bank's debit order system. Plain CSV: the bank's own layout is not known here (PR-9). */
public final class DebitOrderFile {
    private DebitOrderFile() {}

    public record Row(String holder, String branch, String account, String accountType, BigDecimal amount, String reference) {}

    public static final String HEADER = "Account holder,Branch code,Account number,Account type,Amount,Reference,Action date";

    public static String csv(List<Row> rows, LocalDate actionDate) {
        StringBuilder sb = new StringBuilder(HEADER).append("\r\n");
        for (Row r : rows)
            sb.append(q(r.holder())).append(',').append(q(r.branch())).append(',').append(q(r.account())).append(',').append(q(r.accountType())).append(',')
              .append(r.amount().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()).append(',').append(q(r.reference())).append(',').append(actionDate).append("\r\n");
        return sb.toString();
    }

    /** Quotes a text value and blocks spreadsheet formulas (=, +, -, @ at the start). */
    static String q(String s) {
        String t = s == null ? "" : s.replace("\r", " ").replace("\n", " ").trim();
        if (!t.isEmpty() && "=+-@".indexOf(t.charAt(0)) >= 0) t = "'" + t;
        return '"' + t.replace("\"", "\"\"") + '"';
    }

    /** The day the bank takes the money: the collection day this month (or next if it has passed), moved back to the last day of a short month. */
    public static LocalDate actionDate(int collectionDay, LocalDate today) {
        LocalDate d = clamp(today.getYear(), today.getMonthValue(), collectionDay);
        if (d.isBefore(today)) { LocalDate n = today.plusMonths(1); d = clamp(n.getYear(), n.getMonthValue(), collectionDay); }
        return d;
    }

    /** Whether an order with this collection day is taken on {@code date} (day 31 is taken on the last day of a short month). */
    public static boolean collectsOn(int collectionDay, LocalDate date) {
        return clamp(date.getYear(), date.getMonthValue(), collectionDay).equals(date);
    }

    private static LocalDate clamp(int y, int m, int day) { return LocalDate.of(y, m, Math.min(day, java.time.YearMonth.of(y, m).lengthOfMonth())); }
}
