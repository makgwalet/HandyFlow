package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Annual basic pay by occupational level and by gender and race group: how many people, the highest, the lowest, the mean and the median. The shape
 * an income-differential statement is worked from. A worksheet, not the form: it uses basic salary only (no allowances, benefits, bonuses or
 * employer contributions), because which payments are fixed and which variable, and what the form leaves out, is for the company's equity adviser
 * to settle against the current form. Pure.
 */
public final class EquityPayRules {

    private EquityPayRules() {}

    /** An hourly rate has no yearly figure without hours worked, so it is not counted here. */
    public static BigDecimal annual(String salaryType, BigDecimal gross) {
        if (gross == null || gross.signum() < 0 || salaryType == null) return null;
        return switch (salaryType.trim().toUpperCase()) {
            case "MONTHLY" -> gross.multiply(BigDecimal.valueOf(12));
            case "WEEKLY" -> gross.multiply(BigDecimal.valueOf(52));
            default -> null;
        };
    }

    /** {@code column} is null for the whole level. Amounts are whole rand. */
    public record Group(String level, String label, String column, int count, BigDecimal highest, BigDecimal lowest, BigDecimal mean, BigDecimal median) {}

    public record Result(List<Group> groups, int notCounted) {}

    public static Result summarise(List<EquityRules.Person> people, List<BigDecimal> annual) {
        if (people.size() != annual.size()) throw new IllegalArgumentException("one pay figure for each person");
        Map<String, List<BigDecimal>> byGroup = new LinkedHashMap<>();
        int skipped = 0;
        for (int i = 0; i < people.size(); i++) {
            BigDecimal a = annual.get(i);
            if (a == null) { skipped++; continue; }
            EquityRules.Person p = people.get(i);
            String level = p.level() != null && EquityRules.LEVELS.containsKey(p.level()) ? p.level() : EquityRules.NOT_SET;
            byGroup.computeIfAbsent(level + "|", k -> new ArrayList<>()).add(a);
            byGroup.computeIfAbsent(level + "|" + EquityRules.column(p), k -> new ArrayList<>()).add(a);
        }
        List<String> levels = new ArrayList<>(EquityRules.LEVELS.keySet());
        levels.add(EquityRules.NOT_SET);
        List<String> columns = new ArrayList<>(EquityRules.COLUMNS);
        List<Group> out = new ArrayList<>();
        for (String level : levels) {
            String label = level.equals(EquityRules.NOT_SET) ? "No level set yet" : EquityRules.LEVELS.get(level);
            List<String> keys = new ArrayList<>();
            keys.add("");
            keys.addAll(columns);
            for (String col : keys) {
                List<BigDecimal> v = byGroup.get(level + "|" + col);
                if (v == null) continue;
                out.add(group(level, label, col.isEmpty() ? null : col, v));
            }
        }
        return new Result(out, skipped);
    }

    private static Group group(String level, String label, String column, List<BigDecimal> values) {
        List<BigDecimal> s = new ArrayList<>(values);
        s.sort(Comparator.naturalOrder());
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal b : s) sum = sum.add(b);
        int n = s.size();
        BigDecimal median = n % 2 == 1 ? s.get(n / 2) : s.get(n / 2 - 1).add(s.get(n / 2)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        return new Group(level, label, column, n, rand(s.get(n - 1)), rand(s.get(0)), rand(sum.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP)), rand(median));
    }

    private static BigDecimal rand(BigDecimal v) { return v.setScale(0, RoundingMode.HALF_UP); }
}
