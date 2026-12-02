package za.co.handyflow.platform.desk.domain.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Pure rules for Desk reports: the reporting period, ageing buckets, percentages and safe CSV cells. */
public final class DeskReportRules {

    private DeskReportRules() {}

    public static final int DEFAULT_DAYS = 30;
    public static final int MAX_DAYS = 366;
    public static final int MAX_CSV_ROWS = 5000;

    public static LocalDate defaultFrom(LocalDate today) { return today.minusDays(DEFAULT_DAYS - 1L); }

    /** What is wrong with the period, or null. Both dates are inclusive; the future is not reportable. */
    public static String periodProblem(LocalDate from, LocalDate to, LocalDate today) {
        if (from == null || to == null) return "Choose a start and an end date.";
        if (to.isBefore(from)) return "The end date cannot be before the start date.";
        if (to.isAfter(today)) return "The end date cannot be in the future.";
        if (from.plusDays(MAX_DAYS).isBefore(to)) return "A report can cover at most " + MAX_DAYS + " days.";
        return null;
    }

    public static int days(LocalDate from, LocalDate to) { return (int) (to.toEpochDay() - from.toEpochDay()) + 1; }

    /** Open-ticket age bucket by whole days since the ticket was created. */
    public static String ageingBucket(long ageDays) {
        if (ageDays <= 1) return "0-1 days";
        if (ageDays <= 7) return "2-7 days";
        if (ageDays <= 30) return "8-30 days";
        return "Over 30 days";
    }

    public static List<String> ageingBuckets() { return List.of("0-1 days", "2-7 days", "8-30 days", "Over 30 days"); }

    /** Whole percent of part in total, or null when there is nothing to measure. */
    public static Integer percent(long part, long total) {
        if (total <= 0) return null;
        return (int) Math.round(part * 100.0 / total);
    }

    /** One value per day from..to, zero where the map has no entry, so charts have no gaps. */
    public static List<Long> fillDays(LocalDate from, LocalDate to, Map<LocalDate, Long> counts) {
        List<Long> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) out.add(counts.getOrDefault(d, 0L));
        return out;
    }

    /** Hours rounded to one decimal, or null when unknown. */
    public static Double hours(Double raw) { return raw == null ? null : Math.round(raw * 10.0) / 10.0; }

    /**
     * A value that is safe to put in a CSV a spreadsheet will open: quoted when needed, and a leading = + - @ or tab is
     * defused so it is not run as a formula.
     */
    public static String csvCell(String value) {
        if (value == null) return "";
        String v = value.replace("\r", " ").replace("\n", " ");
        if (!v.isEmpty() && "=+-@\t".indexOf(v.charAt(0)) >= 0) v = "'" + v;
        if (v.contains(",") || v.contains("\"")) v = "\"" + v.replace("\"", "\"\"") + "\"";
        return v;
    }

    public static String csvRow(List<String> cells) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) { if (i > 0) b.append(','); b.append(csvCell(cells.get(i))); }
        return b.toString();
    }
}
