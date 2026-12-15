package za.co.handyflow.platform.bookings.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * The numbers on the Bookings report. Pure.
 * The no-show rate counts only appointments that have happened (completed or no-show): a cancelled or still-to-come booking is neither.
 * Revenue is the price of completed appointments only. "Lost to no-shows" is the price of appointments marked no-show.
 */
public final class ReportRules {

    private ReportRules() {}

    public static final int MAX_DAYS = 366;

    /** What is wrong with the date range, or null when it can be reported on. */
    public static String problem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Choose the first and last day.";
        if (to.isBefore(from)) return "The last day cannot be before the first day.";
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) return "Choose at most one year at a time.";
        return null;
    }

    /** n out of d as a percentage with one decimal; null when d is zero (no rate to speak of). */
    public static Double percent(long n, long d) {
        return d <= 0 ? null : Math.round(n * 1000.0 / d) / 10.0;
    }

    /** No-show percentage among appointments that happened. */
    public static Double noShowPercent(long completed, long noShow) { return percent(noShow, completed + noShow); }

    /** Minutes as hours with one decimal. */
    public static double hours(long minutes) { return Math.round(minutes / 6.0) / 10.0; }

    /** Revenue earned for each hour of completed appointments; null when there are none. */
    public static BigDecimal revenuePerHour(BigDecimal revenue, long completedMinutes) {
        if (revenue == null || completedMinutes <= 0) return null;
        return revenue.multiply(BigDecimal.valueOf(60)).divide(BigDecimal.valueOf(completedMinutes), 2, RoundingMode.HALF_UP);
    }

    /** Average price of a completed appointment; null when there are none. */
    public static BigDecimal average(BigDecimal revenue, long completed) {
        if (revenue == null || completed <= 0) return null;
        return revenue.divide(BigDecimal.valueOf(completed), 2, RoundingMode.HALF_UP);
    }

    public record Count(int key, int count) {}

    /** The key with the highest count (the lowest key on a tie); null when nothing was counted. */
    public static Integer busiest(List<Count> counts) {
        Count best = null;
        for (Count c : counts) if (c.count() > 0 && (best == null || c.count() > best.count() || (c.count() == best.count() && c.key() < best.key()))) best = c;
        return best == null ? null : best.key();
    }

    /** A count for every key from lo to hi, zero where nothing was counted, in order. */
    public static List<Count> fill(List<Count> counts, int lo, int hi) {
        java.util.ArrayList<Count> out = new java.util.ArrayList<>();
        for (int k = lo; k <= hi; k++) {
            int n = 0;
            for (Count c : counts) if (c.key() == k) n += c.count();
            out.add(new Count(k, n));
        }
        return out;
    }
}
