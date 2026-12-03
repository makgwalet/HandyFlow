package za.co.handyflow.platform.accountant.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Reads a series of daily snapshot values. Every attention metric is "lower is better". Pure, so it is tested without Spring. */
public final class AttentionTrendRules {
    private AttentionTrendRules() {}

    public static final String BETTER = "BETTER", WORSE = "WORSE", SAME = "SAME", UNKNOWN = "UNKNOWN";

    public record Change(BigDecimal difference, BigDecimal percent, String direction) {}

    /** Latest against the earliest value in the window; UNKNOWN with fewer than two points. */
    public static Change change(List<BigDecimal> values) {
        if (values == null || values.size() < 2) return new Change(null, null, UNKNOWN);
        BigDecimal first = values.get(0), last = values.get(values.size() - 1), diff = last.subtract(first);
        BigDecimal pct = first.signum() == 0 ? null : diff.multiply(BigDecimal.valueOf(100)).divide(first.abs(), 0, RoundingMode.HALF_UP);
        return new Change(diff, pct, diff.signum() == 0 ? SAME : diff.signum() < 0 ? BETTER : WORSE);
    }

    /** Keeps at most {@code max} values, evenly spread and always including the last, so a long window still draws a small chart. */
    public static List<BigDecimal> thin(List<BigDecimal> values, int max) {
        if (values.size() <= max || max < 2) return values;
        java.util.ArrayList<BigDecimal> out = new java.util.ArrayList<>();
        for (int i = 0; i < max; i++) out.add(values.get((int) Math.round(i * (values.size() - 1) / (double) (max - 1))));
        return out;
    }
}
