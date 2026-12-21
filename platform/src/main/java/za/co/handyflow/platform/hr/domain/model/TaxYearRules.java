package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Checks on a tax year's figures before they are saved or approved. Pure, so it runs without a database. These catch typing
 * mistakes (a missing bracket, a base tax that does not follow from the line below); they do not say the figures match SARS.
 */
public final class TaxYearRules {
    private TaxYearRules() {}

    public record Bracket(BigDecimal from, BigDecimal to, BigDecimal baseTax, BigDecimal ratePercent) {}

    public record Draft(int taxYear, LocalDate effectiveFrom, LocalDate effectiveTo, List<Bracket> brackets,
                        BigDecimal primaryRebate, BigDecimal secondaryRebate, BigDecimal tertiaryRebate,
                        BigDecimal uifMonthlyCeiling, BigDecimal uifRateEmployee, BigDecimal uifRateEmployer,
                        BigDecimal sdlRate, BigDecimal sdlThreshold, BigDecimal retirementCapAmount, BigDecimal retirementCapPct,
                        BigDecimal travelTaxablePct, BigDecimal mtcTaxpayer, BigDecimal mtcFirstDependant, BigDecimal mtcAdditional,
                        String sourceNote) {}

    /** The base tax of a line may differ from what the line below gives by this much (SARS rounds to whole rand). */
    static final BigDecimal BASE_TAX_TOLERANCE = new BigDecimal("1.00");

    /** "2027/28" for tax year 2028. */
    public static String label(int taxYear) { return (taxYear - 1) + "/" + String.format("%02d", taxYear % 100); }

    public static LocalDate startOf(int taxYear) { return LocalDate.of(taxYear - 1, 3, 1); }

    public static LocalDate endOf(int taxYear) { return YearMonth.of(taxYear, 2).atEndOfMonth(); }

    /** The tax year a date falls in. 1 March starts the next one. */
    public static int taxYearOf(LocalDate d) { return d.getMonthValue() >= 3 ? d.getYear() + 1 : d.getYear(); }

    /** Every problem found, in the order a person would fix them. Empty means the figures are consistent. */
    public static List<String> problems(Draft d) {
        List<String> out = new ArrayList<>();
        if (d.taxYear() < 2020 || d.taxYear() > 2100) out.add("The tax year must be the year it ends, for example 2028.");
        else {
            if (!startOf(d.taxYear()).equals(d.effectiveFrom())) out.add("The year must start on 1 March " + (d.taxYear() - 1) + ".");
            if (!endOf(d.taxYear()).equals(d.effectiveTo())) out.add("The year must end on the last day of February " + d.taxYear() + ".");
        }
        if (d.sourceNote() == null || d.sourceNote().isBlank() || d.sourceNote().trim().length() < 10)
            out.add("Say where the figures came from (the SARS page and the date it was read).");
        brackets(d.brackets(), out);
        rebates(d, out);
        BigDecimal one = BigDecimal.ONE;
        if (!positive(d.uifMonthlyCeiling())) out.add("The UIF monthly ceiling must be more than zero.");
        if (!between(d.uifRateEmployee(), BigDecimal.ZERO, new BigDecimal("0.1"))) out.add("The employee UIF rate must be a fraction between 0 and 0.1 (1% is 0.01).");
        if (!between(d.uifRateEmployer(), BigDecimal.ZERO, new BigDecimal("0.1"))) out.add("The employer UIF rate must be a fraction between 0 and 0.1 (1% is 0.01).");
        if (!between(d.sdlRate(), BigDecimal.ZERO, new BigDecimal("0.1"))) out.add("The SDL rate must be a fraction between 0 and 0.1 (1% is 0.01).");
        if (d.sdlThreshold() == null || d.sdlThreshold().signum() < 0) out.add("The SDL threshold cannot be negative.");
        if (!positive(d.retirementCapAmount())) out.add("The retirement deduction cap amount must be more than zero.");
        if (d.retirementCapPct() == null || d.retirementCapPct().signum() <= 0 || d.retirementCapPct().compareTo(one) > 0)
            out.add("The retirement deduction cap percentage must be a fraction above 0 and up to 1 (27.5% is 0.275).");
        if (d.travelTaxablePct() == null || d.travelTaxablePct().signum() <= 0 || d.travelTaxablePct().compareTo(one) > 0)
            out.add("The taxable share of a travel allowance must be a fraction above 0 and up to 1 (80% is 0.8).");
        if (!positive(d.mtcTaxpayer()) || !positive(d.mtcFirstDependant()) || !positive(d.mtcAdditional()))
            out.add("The three medical tax credit amounts must each be more than zero.");
        return out;
    }

    private static void brackets(List<Bracket> b, List<String> out) {
        if (b == null || b.isEmpty()) { out.add("Enter the tax brackets."); return; }
        if (b.get(0).from() == null || b.get(0).from().signum() != 0) out.add("The first bracket must start at 0.");
        for (int i = 0; i < b.size(); i++) {
            Bracket x = b.get(i);
            int n = i + 1;
            if (x.from() == null || x.baseTax() == null || x.ratePercent() == null) { out.add("Bracket " + n + " is missing a figure."); continue; }
            boolean last = i == b.size() - 1;
            if (last && x.to() != null) out.add("The last bracket must have no upper limit.");
            if (!last && x.to() == null) { out.add("Only the last bracket may have no upper limit."); continue; }
            if (x.to() != null && x.to().compareTo(x.from()) <= 0) out.add("Bracket " + n + " must end above where it starts.");
            if (x.ratePercent().signum() < 0 || x.ratePercent().compareTo(new BigDecimal("100")) > 0)
                out.add("Bracket " + n + ": the rate is a percentage between 0 and 100 (18% is 18).");
            if (i == 0 && x.baseTax().signum() != 0) out.add("The first bracket's base tax must be 0.");
            if (!last) {
                Bracket next = b.get(i + 1);
                if (next.from() == null) continue;
                if (x.to() != null && x.to().compareTo(next.from()) != 0) out.add("Bracket " + n + " ends at " + x.to().toPlainString() + " but bracket " + (n + 1) + " starts at " + next.from().toPlainString() + ".");
                if (next.ratePercent() != null && next.ratePercent().compareTo(x.ratePercent()) <= 0) out.add("Rates must rise from one bracket to the next (bracket " + (n + 1) + ").");
                if (next.baseTax() != null && x.to() != null) {
                    BigDecimal expected = x.baseTax().add(x.to().subtract(x.from()).multiply(x.ratePercent()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
                    if (expected.subtract(next.baseTax()).abs().compareTo(BASE_TAX_TOLERANCE) > 0)
                        out.add("Bracket " + (n + 1) + " base tax is " + next.baseTax().toPlainString() + " but the bracket above it gives " + expected.toPlainString() + ".");
                }
            }
        }
    }

    private static void rebates(Draft d, List<String> out) {
        if (!positive(d.primaryRebate()) || !positive(d.secondaryRebate()) || !positive(d.tertiaryRebate())) { out.add("Enter the primary, secondary and tertiary rebates."); return; }
        if (d.primaryRebate().compareTo(d.secondaryRebate()) <= 0 || d.secondaryRebate().compareTo(d.tertiaryRebate()) <= 0)
            out.add("The primary rebate must be more than the secondary, and the secondary more than the tertiary.");
    }

    /** Why this person may not approve, or null when they may. The approver must be a second person. */
    public static String approvalProblem(UUID preparedBy, UUID approver, String note) {
        if (approver == null) return "The approving administrator could not be identified.";
        if (preparedBy == null) return "Nobody is recorded as having entered this year, so it cannot be approved. Enter it again.";
        if (preparedBy.equals(approver)) return "A second person must approve this year. You entered it.";
        if (note == null || note.isBlank()) return "Say what you checked against the SARS pages.";
        return null;
    }

    private static boolean positive(BigDecimal v) { return v != null && v.signum() > 0; }

    private static boolean between(BigDecimal v, BigDecimal lo, BigDecimal hi) { return v != null && v.compareTo(lo) >= 0 && v.compareTo(hi) <= 0; }
}
