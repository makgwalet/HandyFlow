package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Report helpers: date ranges, turnaround in days, and CSV text that is safe to open in a spreadsheet. */
public final class ReportRules {
    private ReportRules() {}

    public static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    public static final int MAX_RANGE_DAYS = 800;

    public static String rangeProblem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Say the first and last date.";
        if (to.isBefore(from)) return "The last date cannot be before the first date.";
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) return "Choose a range of at most about two years.";
        return null;
    }

    /** Days between two moments, one decimal place; null when either is missing or the order is wrong. */
    public static BigDecimal days(Instant from, Instant to) {
        if (from == null || to == null || to.isBefore(from)) return null;
        return BigDecimal.valueOf(ChronoUnit.MINUTES.between(from, to)).divide(BigDecimal.valueOf(1440), 1, RoundingMode.HALF_UP);
    }

    public static BigDecimal average(List<BigDecimal> values) {
        List<BigDecimal> present = values.stream().filter(v -> v != null).toList();
        if (present.isEmpty()) return null;
        BigDecimal sum = present.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(present.size()), 1, RoundingMode.HALF_UP);
    }

    /** True when the run was finalised on a day after its pay date (South African time). */
    public static boolean finalisedLate(Instant finalisedAt, LocalDate payDate) {
        return finalisedAt != null && payDate != null && finalisedAt.atZone(ZONE).toLocalDate().isAfter(payDate);
    }

    /** One CSV field. Text starting with = + - @ is prefixed with a quote so a spreadsheet does not run it as a formula. */
    public static String csvCell(Object value) {
        if (value == null) return "";
        String s = value instanceof BigDecimal b ? b.toPlainString() : value.toString();
        if (!(value instanceof Number) && !s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    public static String csv(List<String> headers, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.join(",", headers.stream().map(ReportRules::csvCell).toList())).append("\r\n");
        for (List<Object> row : rows) {
            sb.append(String.join(",", row.stream().map(ReportRules::csvCell).toList())).append("\r\n");
        }
        return sb.toString();
    }

    public static String fileName(String key, LocalDate from, LocalDate to, String extension) {
        return "report-" + key + (from != null && to != null ? "-" + from + "-to-" + to : "") + "." + extension;
    }
}
