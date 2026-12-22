package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * The small line printed under "Overtime" on a payslip: the time worked and the rate it was paid at, from the claims the pay run took. It is only printed
 * when those claims add up to the overtime on the payslip, so the line never contradicts the amount (an older payslip, or one whose claims were changed
 * afterwards, simply shows the amount as before). Display only: nothing here changes any figure. Pure.
 */
public final class OvertimeDetailRules {

    private OvertimeDetailRules() {}

    public static final String SUNDAY = "SUNDAY";

    public record Claim(String kind, int minutes, BigDecimal multiplier, BigDecimal amount) {}

    /** "1 h 30 min", "45 min", "2 h". */
    static String duration(int minutes) {
        int h = minutes / 60, m = minutes % 60;
        if (h == 0) return m + " min";
        return m == 0 ? h + " h" : h + " h " + m + " min";
    }

    static String times(BigDecimal multiplier) { return multiplier.stripTrailingZeros().toPlainString(); }

    /** The detail line, or null when there is nothing to say or the claims do not add up to the payslip's overtime. */
    public static String detail(List<Claim> claims, BigDecimal payslipOvertime) {
        if (claims == null || claims.isEmpty() || payslipOvertime == null) return null;
        BigDecimal sum = BigDecimal.ZERO;
        for (Claim c : claims) {
            if (c.multiplier() == null || c.amount() == null || c.minutes() <= 0) return null;
            sum = sum.add(c.amount());
        }
        if (sum.subtract(payslipOvertime).abs().compareTo(new BigDecimal("0.01")) > 0) return null;
        // Group by day type and rate, lowest rate first.
        TreeMap<String, int[]> groups = new TreeMap<>();
        for (Claim c : claims) {
            boolean sunday = SUNDAY.equalsIgnoreCase(c.kind());
            String key = (sunday ? "1" : "0") + String.format(java.util.Locale.ROOT, "%08.2f", c.multiplier().setScale(2, RoundingMode.HALF_UP)) + "|" + times(c.multiplier());
            groups.computeIfAbsent(key, k -> new int[1])[0] += c.minutes();
        }
        List<String> parts = new ArrayList<>();
        for (var e : groups.entrySet()) {
            boolean sunday = e.getKey().startsWith("1");
            parts.add((sunday ? "Sunday work " : "") + duration(e.getValue()[0]) + " at " + e.getKey().substring(e.getKey().indexOf('|') + 1) + " times the hourly rate");
        }
        return String.join("; ", parts);
    }
}
