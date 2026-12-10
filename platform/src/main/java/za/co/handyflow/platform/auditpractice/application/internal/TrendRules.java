package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Month buckets for the firm trends. Pure, so tested without Spring or a database. Counts only: no target, no score. */
public final class TrendRules {

    private TrendRules() {}

    public static final int DEFAULT_MONTHS = 12;
    public static final int MAX_MONTHS = 36;

    /** Keeps the number of months inside 1..36; nothing given means 12. */
    public static int clamp(Integer months) {
        if (months == null) return DEFAULT_MONTHS;
        return Math.max(1, Math.min(MAX_MONTHS, months));
    }

    /** The months ending with the one that holds {@code today}, oldest first, as YYYY-MM. */
    public static List<String> months(LocalDate today, int n) {
        List<String> out = new ArrayList<>();
        YearMonth end = YearMonth.from(today);
        for (int i = n - 1; i >= 0; i--) out.add(end.minusMonths(i).toString());
        return out;
    }

    /** The first day of the oldest month, to bound the queries. */
    public static LocalDate from(LocalDate today, int n) {
        return YearMonth.from(today).minusMonths(n - 1L).atDay(1);
    }

    /** One value per month, zero where nothing was recorded. */
    public static List<Integer> fill(List<String> months, Map<String, Integer> found) {
        List<Integer> out = new ArrayList<>();
        for (String m : months) out.add(found.getOrDefault(m, 0));
        return out;
    }
}
