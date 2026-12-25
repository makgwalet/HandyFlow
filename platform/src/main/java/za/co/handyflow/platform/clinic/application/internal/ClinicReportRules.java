package za.co.handyflow.platform.clinic.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Rules for the Clinic reports (patch 1003): the period, the total row and the CSV file. Pure, so it is tested without Spring.
 * A report holds totals only. It never names a patient.
 */
public final class ClinicReportRules {

    private ClinicReportRules() {}

    /** The longest period a report covers, in days (a year and a leap day). */
    static final int MAX_DAYS = 366;

    /** A finished report: a title, column names, rows of text and numbers, and short notes in plain words. */
    public record Table(String key, String title, List<String> columns, List<List<Object>> rows, List<String> notes) {}

    /** Both dates are needed, the start may not be after the end, and the period may not be longer than a year. */
    public static void checkPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null) throw new IllegalArgumentException("Choose the first and last day of the report.");
        if (to.isBefore(from)) throw new IllegalArgumentException("The first day cannot be after the last day.");
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) throw new IllegalArgumentException("A report can cover at most " + MAX_DAYS + " days. Choose a shorter period.");
    }

    /** Adds a Total row that sums every column from {@code firstSumColumn} on; the label goes in the first column. */
    public static List<List<Object>> withTotal(List<List<Object>> rows, int columns, int firstSumColumn) {
        List<List<Object>> out = new ArrayList<>(rows);
        if (rows.isEmpty()) return out;
        List<Object> total = new ArrayList<>();
        for (int c = 0; c < columns; c++) {
            if (c == 0) { total.add("Total"); continue; }
            if (c < firstSumColumn) { total.add(""); continue; }
            BigDecimal sum = BigDecimal.ZERO;
            boolean money = false;
            for (List<Object> r : rows) {
                Object v = r.get(c);
                if (v instanceof BigDecimal b) { sum = sum.add(b); money = true; }
                else if (v instanceof Number n) sum = sum.add(BigDecimal.valueOf(n.longValue()));
            }
            total.add(money ? sum : (Object) sum.longValue());
        }
        out.add(total);
        return out;
    }

    /**
     * The CSV file text. Money has two decimals and a dot; text is quoted when needed; a cell that starts with = + - @ or a tab or
     * return gets a leading apostrophe so a spreadsheet will not run it as a formula. Lines end with CRLF. Numbers are not touched
     * by the formula guard, so a negative amount stays a number.
     */
    public static String csv(Table t) {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // so Excel reads the UTF-8 file correctly
        sb.append(line(t.columns().stream().map(c -> (Object) c).toList()));
        for (List<Object> r : t.rows()) sb.append(line(r));
        return sb.toString();
    }

    private static String line(List<Object> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(cell(cells.get(i)));
        }
        return sb.append("\r\n").toString();
    }

    static String cell(Object v) {
        if (v == null) return "";
        if (v instanceof BigDecimal b) return b.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        if (v instanceof Number n) return String.valueOf(n.longValue());
        String s = v.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    /** A safe file name: letters, digits and dashes only. */
    public static String fileName(String key, LocalDate from, LocalDate to) {
        String k = key.replaceAll("[^A-Za-z0-9-]", "");
        return "clinic-" + k + (from != null && to != null ? "-" + from + "-to-" + to : "") + ".csv";
    }
}
