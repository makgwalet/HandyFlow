package za.co.handyflow.platform.creative.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;

/** Money and checks for freelancer cost. Pure. Everything is in rand, excluding VAT; a foreign rate is converted with the exchange rate on the record. */
public final class CreFreelancerRules {

    private CreFreelancerRules() {}

    public static final Set<String> RATE_TYPES = Set.of("HOURLY", "DAILY");
    public static final BigDecimal MAX_RATE = new BigDecimal("10000000");
    /** Most one entry can be: a day's hours for an hourly freelancer, a whole day for a daily one. */
    public static final BigDecimal MAX_HOURS_PER_ENTRY = new BigDecimal("24");
    public static final BigDecimal MAX_DAYS_PER_ENTRY = BigDecimal.ONE;
    public static final int MAX_DOCUMENTS = 20;

    /** The problem with these terms, or null. A foreign currency needs an exchange rate to rand; rand needs none. */
    public static String problem(String name, String rateType, BigDecimal rate, String currency, BigDecimal exchangeRate) {
        if (name == null || name.isBlank()) return "Give the freelancer's name.";
        if (rateType == null || !RATE_TYPES.contains(rateType)) return "The rate is either HOURLY or DAILY.";
        if (rate == null || rate.signum() < 0 || rate.compareTo(MAX_RATE) > 0) return "The rate must be zero or more.";
        if (currency == null || !currency.matches("[A-Z]{3}")) return "Use a three-letter currency code, for example ZAR or USD.";
        if (!"ZAR".equals(currency) && (exchangeRate == null || exchangeRate.signum() <= 0)) return "Give the exchange rate to rand for " + currency + ".";
        return null;
    }

    /** The problem with an entry's units for this kind of rate, or null. Hours are up to 24 an entry; days are up to 1 (use 0.5 for half a day). */
    public static String unitsProblem(String rateType, BigDecimal units) {
        if (units == null || units.signum() <= 0) return "Enter the " + ("DAILY".equals(rateType) ? "days" : "hours") + " worked.";
        BigDecimal max = "DAILY".equals(rateType) ? MAX_DAYS_PER_ENTRY : MAX_HOURS_PER_ENTRY;
        if (units.compareTo(max) > 0) return "One entry is at most " + max.toPlainString() + ("DAILY".equals(rateType) ? " day" : " hours") + ". Add another entry for another date.";
        if (units.scale() > 2 && units.stripTrailingZeros().scale() > 2) return "Use at most two decimals.";
        return null;
    }

    /** Rand per unit: rand rates are used as they are; others are multiplied by the exchange rate. */
    public static BigDecimal exchange(String currency, BigDecimal exchangeRate) {
        return "ZAR".equals(currency) || exchangeRate == null ? BigDecimal.ONE : exchangeRate;
    }

    public static BigDecimal cost(BigDecimal units, BigDecimal rate, BigDecimal fx) {
        return units.multiply(rate).multiply(fx).setScale(2, RoundingMode.HALF_UP);
    }

    /** One entry as the totals see it. {@code rate} and {@code fx} are the approved ones when approved, otherwise the freelancer's current ones. */
    public record Line(BigDecimal units, boolean billable, boolean approved, BigDecimal rate, BigDecimal fx) {}

    public record Totals(BigDecimal approvedUnits, BigDecimal pendingUnits, BigDecimal billableUnits, BigDecimal nonBillableUnits, BigDecimal approvedCost, BigDecimal pendingCost) {}

    public static Totals totals(List<Line> lines) {
        BigDecimal approvedUnits = BigDecimal.ZERO, pendingUnits = BigDecimal.ZERO, billable = BigDecimal.ZERO, nonBillable = BigDecimal.ZERO;
        BigDecimal approvedCost = BigDecimal.ZERO, pendingCost = BigDecimal.ZERO;
        for (Line l : lines) {
            BigDecimal c = l.units().multiply(l.rate()).multiply(l.fx());
            if (l.approved()) { approvedUnits = approvedUnits.add(l.units()); approvedCost = approvedCost.add(c); }
            else { pendingUnits = pendingUnits.add(l.units()); pendingCost = pendingCost.add(c); }
            if (l.billable()) billable = billable.add(l.units()); else nonBillable = nonBillable.add(l.units());
        }
        // Added up unrounded and rounded once, the same way the job's costing adds them, so the two figures agree.
        return new Totals(approvedUnits, pendingUnits, billable, nonBillable, approvedCost.setScale(2, RoundingMode.HALF_UP), pendingCost.setScale(2, RoundingMode.HALF_UP));
    }
}
