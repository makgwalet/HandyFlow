package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pure rules for how many leave days a person is entitled to. The standard figures (15 annual days a year, 30 sick days in a 36-month
 * cycle, 3 family responsibility days) apply until the company or the employee is given a figure. An employee's own figure wins over the
 * company's, and the company's over the standard. A figure can be higher than the legal minimum (a company's own policy) or follow a longer
 * working week; which figure is right for a person is for HR and the employment contract, not decided here.
 */
public final class LeaveEntitlementRules {

    private LeaveEntitlementRules() {}

    public static final BigDecimal STANDARD_ANNUAL = new BigDecimal("15");
    public static final BigDecimal STANDARD_SICK = new BigDecimal("30");
    public static final BigDecimal STANDARD_FAMILY = new BigDecimal("3");
    public static final BigDecimal MAX_ANNUAL = new BigDecimal("60");
    public static final BigDecimal MAX_SICK = new BigDecimal("180");
    public static final BigDecimal MAX_FAMILY = new BigDecimal("30");
    /** One annual day is earned for every 17 weekdays when the entitlement is 15; other entitlements scale from that (15 x 17 = 255). */
    private static final BigDecimal ANNUAL_BASIS = new BigDecimal("255");
    /** The first six months of sick leave: one day for every 26 days worked when the cycle is 30 days. */
    private static final BigDecimal SICK_BASIS = new BigDecimal("780");

    /** Days a year and cycle. A null figure means "not set here". */
    public record Figures(BigDecimal annual, BigDecimal sick, BigDecimal family) {
        public static final Figures NONE = new Figures(null, null, null);
        public boolean isEmpty() { return annual == null && sick == null && family == null; }
    }

    /** The figures in force: the employee's, else the company's, else the standard. */
    public static Figures resolve(Figures employee, Figures company) {
        Figures e = employee == null ? Figures.NONE : employee;
        Figures c = company == null ? Figures.NONE : company;
        return new Figures(first(e.annual(), c.annual(), STANDARD_ANNUAL), first(e.sick(), c.sick(), STANDARD_SICK),
                first(e.family(), c.family(), STANDARD_FAMILY));
    }

    private static BigDecimal first(BigDecimal a, BigDecimal b, BigDecimal c) { return a != null ? a : b != null ? b : c; }

    /** @return why these figures cannot be saved, or null. A null figure is allowed: it means "use the next level". */
    public static String problem(Figures f) {
        String a = one("Annual leave", f.annual(), MAX_ANNUAL);
        if (a != null) return a;
        String s = one("Sick leave", f.sick(), MAX_SICK);
        if (s != null) return s;
        return one("Family responsibility leave", f.family(), MAX_FAMILY);
    }

    private static String one(String what, BigDecimal v, BigDecimal max) {
        if (v == null) return null;
        if (v.signum() <= 0) return what + " days must be more than zero. Leave it blank to use the standard.";
        if (v.compareTo(max) > 0) return what + " days cannot be more than " + max.toPlainString() + ".";
        if (v.scale() > 2 && v.stripTrailingZeros().scale() > 2) return what + " days can have at most two decimals.";
        return null;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason for the change, so it can be explained later." : null;
    }

    /** Annual days earned from {@code weekdays} weekdays worked in the year: the standard 1 for every 17, scaled to the entitlement, capped at it. */
    public static BigDecimal annualEarned(int weekdays, BigDecimal annualDays) {
        BigDecimal earned = BigDecimal.valueOf(weekdays).multiply(annualDays).divide(ANNUAL_BASIS, 2, RoundingMode.DOWN);
        return earned.min(annualDays);
    }

    /** Sick days earned in the first six months from {@code weekdays} days worked: whole days, one for every 26 when the cycle is 30. */
    public static BigDecimal sickEarnedFirstSixMonths(int weekdays, BigDecimal sickDays) {
        return BigDecimal.valueOf(weekdays).multiply(sickDays).divide(SICK_BASIS, 0, RoundingMode.DOWN);
    }

    /** A short sentence for the screen. */
    public static String describe(Figures f) {
        return "annual " + show(f.annual()) + ", sick " + show(f.sick()) + ", family " + show(f.family());
    }

    private static String show(BigDecimal v) { return v == null ? "standard" : v.stripTrailingZeros().toPlainString(); }
}
