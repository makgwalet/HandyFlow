package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * What a company pays during maternity, paternity, study and parental leave. Pure functions; nothing here reads a database.
 * Until a company sets a rule the answer is full pay, which is how payroll behaved before rules existed. UNPAID leave is always unpaid and
 * has no rule. Annual, sick and family responsibility leave are paid and have no rule either.
 */
public final class LeavePayRules {

    private LeavePayRules() {}

    public static final String FULL = "FULL", NONE = "NONE", PERCENT = "PERCENT";
    public static final List<String> MODES = List.of(FULL, NONE, PERCENT);
    /** The leave types a company may choose a pay rule for. */
    public static final List<String> RULE_TYPES = List.of(LeaveRules.MATERNITY, LeaveRules.PATERNITY, LeaveRules.STUDY, LeaveRules.PARENTAL);

    public record Rule(String mode, BigDecimal percent) {}

    public static final Rule DEFAULT = new Rule(FULL, null);

    public static boolean hasRule(String leaveType) { return leaveType != null && RULE_TYPES.contains(leaveType); }

    /** First problem with a rule a person is trying to set, or null. */
    public static String problem(String leaveType, String mode, BigDecimal percent) {
        if (!hasRule(leaveType)) return "A pay rule can only be set for maternity, paternity, study or parental leave.";
        if (mode == null || !MODES.contains(mode)) return "Choose whether the leave is paid in full, not paid, or paid at a percentage.";
        if (PERCENT.equals(mode)) {
            if (percent == null) return "Enter the percentage of pay.";
            if (percent.signum() <= 0 || percent.compareTo(new BigDecimal("100")) >= 0)
                return "The percentage must be more than 0 and less than 100. Use \"not paid\" or \"paid in full\" at the ends.";
        } else if (percent != null) {
            return "A percentage only goes with \"paid at a percentage\".";
        }
        return null;
    }

    /** The part of each day of this leave that is taken off pay: 0 for full pay, 1 for none, otherwise what is left of the percentage. */
    public static BigDecimal deductedShare(Rule rule) {
        Rule r = rule == null ? DEFAULT : rule;
        return switch (r.mode()) {
            case NONE -> BigDecimal.ONE;
            case PERCENT -> BigDecimal.ONE.subtract(r.percent().movePointLeft(2)).setScale(4, RoundingMode.HALF_UP);
            default -> BigDecimal.ZERO;
        };
    }

    /** The deducted share for a type of leave, given the company's chosen rules. Types without a rule are not deducted here. */
    public static BigDecimal deductedShare(String leaveType, Map<String, Rule> rules) {
        if (!hasRule(leaveType)) return BigDecimal.ZERO;
        return deductedShare(rules == null ? null : rules.get(leaveType));
    }

    /** True when the company has chosen anything other than full pay for at least one type, so payroll needs to look at that leave. */
    public static boolean anyDeduction(Map<String, Rule> rules) {
        if (rules == null) return false;
        return rules.entrySet().stream().anyMatch(e -> hasRule(e.getKey()) && deductedShare(e.getValue()).signum() > 0);
    }

    /** The types payroll must look at for this company. */
    public static List<String> deductedTypes(Map<String, Rule> rules) {
        if (rules == null) return List.of();
        return RULE_TYPES.stream().filter(t -> deductedShare(rules.get(t)).signum() > 0).toList();
    }

    public static String describe(Rule rule) {
        Rule r = rule == null ? DEFAULT : rule;
        return switch (r.mode()) {
            case NONE -> "Not paid";
            case PERCENT -> "Paid at " + r.percent().stripTrailingZeros().toPlainString() + "% of pay";
            default -> "Paid in full";
        };
    }
}
