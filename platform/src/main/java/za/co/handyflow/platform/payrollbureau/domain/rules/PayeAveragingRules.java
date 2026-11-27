package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.function.UnaryOperator;

/**
 * The year-to-date averaging method for regular pay, for monthly, fortnightly and weekly pay. Each period the pay so far this tax year
 * is annualised (year to date / periods gone x periods in a year), the year's tax is worked out on that, spread over the periods gone, and
 * the PAYE already paid on regular pay is taken off. Bonuses, back pay and notice pay stay outside it, taxed as annual payments on top.
 * <p>
 * With the same pay every period it gives what the periodic method gives. With pay that goes up and down, or a start part-way through the
 * year, it follows the year. It never refunds: a period cannot go below nil, the difference is caught up later.
 * <p>
 * The bureau may not depend on the {@code hr} module, so this is its own copy of the method HR uses; the annual tax itself is passed in
 * (the statutory rules), which keeps this class free of any rates.
 */
public final class PayeAveragingRules {
    private PayeAveragingRules() {}

    public static final String PERIODIC = "PERIODIC", AVERAGING = "AVERAGING";

    public static boolean valid(String method) { return PERIODIC.equals(method) || AVERAGING.equals(method); }

    /**
     * Periods the year to date covers, this one included: from the later of the start of the tax year and the day the person started, to the
     * pay date. Monthly pay counts calendar months. Weekly and fortnightly pay count 7 or 14 day blocks. At least 1, at most the periods in a year.
     */
    public static int periodsElapsed(LocalDate taxYearStart, LocalDate employeeStart, LocalDate payDate, int periodsPerYear) {
        LocalDate from = employeeStart != null && employeeStart.isAfter(taxYearStart) ? employeeStart : taxYearStart;
        int n;
        if (periodsPerYear == 12) {
            n = (payDate.getYear() * 12 + payDate.getMonthValue()) - (from.getYear() * 12 + from.getMonthValue()) + 1;
        } else {
            long days = ChronoUnit.DAYS.between(from, payDate);
            int block = periodsPerYear == 52 ? 7 : periodsPerYear == 26 ? 14 : Math.max(1, 364 / Math.max(1, periodsPerYear));
            n = (int) Math.floorDiv(Math.max(days, 0), block) + 1;
        }
        return Math.max(1, Math.min(periodsPerYear, n));
    }

    /**
     * The PAYE on this period's regular pay.
     *
     * @param periodTaxable this period's regular taxable pay (the annual taxable figure / periods in a year)
     * @param priorTaxable  regular taxable pay of the periods before, this tax year
     * @param priorPaye     PAYE on regular pay of the periods before, this tax year
     * @param n             periods the year to date covers, this one included
     * @param periodsPerYear 12, 26 or 52
     * @param annualTax     the annual PAYE (after rebates and credits) on an annual taxable amount
     */
    public static BigDecimal paye(BigDecimal periodTaxable, BigDecimal priorTaxable, BigDecimal priorPaye, int n, int periodsPerYear,
                                  UnaryOperator<BigDecimal> annualTax) {
        if (n < 1 || periodsPerYear < 1) throw new IllegalArgumentException("Periods must be at least 1.");
        BigDecimal ytd = nvl(priorTaxable).add(periodTaxable);
        BigDecimal annualEquivalent = ytd.multiply(BigDecimal.valueOf(periodsPerYear)).divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
        BigDecimal liability = annualTax.apply(annualEquivalent).multiply(BigDecimal.valueOf(n)).divide(BigDecimal.valueOf(periodsPerYear), 2, RoundingMode.HALF_UP);
        return liability.subtract(nvl(priorPaye)).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * The extra tax a bonus, back pay or notice pay bears: the year's tax on the annualised year to date with the payment added, less the
     * year's tax without it.
     */
    public static BigDecimal annualPaymentTax(BigDecimal periodTaxable, BigDecimal priorTaxable, int n, int periodsPerYear, BigDecimal payment,
                                              UnaryOperator<BigDecimal> annualTax) {
        if (nvl(payment).signum() <= 0) return BigDecimal.ZERO.setScale(2);
        BigDecimal annualEquivalent = nvl(priorTaxable).add(periodTaxable).multiply(BigDecimal.valueOf(periodsPerYear))
                .divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
        return annualTax.apply(annualEquivalent.add(payment)).subtract(annualTax.apply(annualEquivalent)).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nvl(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
