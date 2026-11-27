package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.payrollbureau.domain.model.PayEmployee;
import za.co.handyflow.platform.payrollbureau.domain.model.Payslip;
import za.co.handyflow.platform.payrollbureau.domain.rules.PayComponentRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.PayeAveragingRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.RulesFingerprint;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SarsPayeCalculator;
import za.co.handyflow.platform.shared.SarsPayrollResult;
import za.co.handyflow.platform.shared.StatutoryRulesProvider;
import za.co.handyflow.platform.shared.StatutoryYearRules;

import java.math.BigDecimal;

/**
 * Payroll Bureau's calculation: a thin adapter over the shared {@link SarsPayeCalculator}, with the figures taken from the
 * approved statutory rules of the tax year (through {@link StatutoryRulesProvider}, the same source HR uses). There are no rates
 * or year figures in this class, and no fallback to another year: a run for a year without approved rules is refused.
 * <p>
 * The bureau may not depend on the {@code hr} module; both depend on {@code shared}.
 */
@Slf4j
@Component
public class PayrollBureauEngine {

    private final StatutoryRulesProvider rulesProvider;

    public PayrollBureauEngine(StatutoryRulesProvider rulesProvider) {
        this.rulesProvider = rulesProvider;
    }

    /** Same shape the payslip PDF and the service layer have always used. */
    public record PayrollResult(
            BigDecimal monthlySalary, BigDecimal travelAllowance, BigDecimal medicalAid, BigDecimal pension,
            BigDecimal payeAmount, BigDecimal uifEmployee, BigDecimal uifEmployer, BigDecimal sdlAmount,
            BigDecimal taxableIncome, int taxYear
    ) {
        public BigDecimal totalEarnings() { return monthlySalary.add(travelAllowance); }
        public BigDecimal netPay() {
            return totalEarnings().subtract(payeAmount).subtract(uifEmployee)
                    .subtract(medicalAid).subtract(pension);
        }
    }

    /** The approved rules of the tax year, or a 422 telling the user to load and approve them. */
    public StatutoryYearRules requireRules(int taxYear) {
        try {
            return rulesProvider.rulesFor(taxYear);
        } catch (IllegalStateException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY, "NO_TAX_RULES");
        }
    }

    /** The bureau does not record medical scheme dependants yet, so the taxpayer's own credit is all it can give. */
    public int medicalMembers(PayEmployee employee) {
        BigDecimal medical = employee.getMedicalAidContribution();
        return medical != null && medical.signum() > 0 ? 1 : 0;
    }

    /** What UIF is charged on for this period's pay: capped at the monthly ceiling, less what earlier runs this month used. */
    public BigDecimal uifBase(PayEmployee employee, StatutoryYearRules rules, int periodsPerYear, BigDecimal uifBaseEarlierThisMonth) {
        return uifBase(employee, rules, periodsPerYear, uifBaseEarlierThisMonth, PayComponentRules.Totals.NONE);
    }

    public BigDecimal uifBase(PayEmployee employee, StatutoryYearRules rules, int periodsPerYear, BigDecimal uifBaseEarlierThisMonth,
                              PayComponentRules.Totals extras) {
        BigDecimal pay = employee.getGrossSalary().add(extras.taxable()).add(extras.bonus());
        return periodsPerYear == 12
                ? pay.min(rules.uifMonthlyCeiling())
                : SarsPayeCalculator.uifBase(pay, rules.uifMonthlyCeiling(), uifBaseEarlierThisMonth);
    }

    /** Records on the payslip which rules, formula and inputs produced its figures (slice 1b). */
    public void freeze(Payslip payslip, PayEmployee employee, StatutoryYearRules rules, BigDecimal annualPayroll) {
        freeze(payslip, employee, rules, annualPayroll, 12, BigDecimal.ZERO);
    }

    public void freeze(Payslip payslip, PayEmployee employee, StatutoryYearRules rules, BigDecimal annualPayroll,
                       int periodsPerYear, BigDecimal uifBaseEarlierThisMonth) {
        freeze(payslip, employee, rules, annualPayroll, periodsPerYear, uifBaseEarlierThisMonth, PayComponentRules.Totals.NONE);
    }

    public void freeze(Payslip payslip, PayEmployee employee, StatutoryYearRules rules, BigDecimal annualPayroll,
                       int periodsPerYear, BigDecimal uifBaseEarlierThisMonth, PayComponentRules.Totals extras) {
        payslip.freeze(rules.effectiveFrom(), rules.effectiveTo(), RulesFingerprint.of(rules), RulesFingerprint.formulaFor(periodsPerYear),
                employee.getDateOfBirth(), medicalMembers(employee), annualPayroll);
        payslip.recordPeriodic(periodsPerYear, uifBase(employee, rules, periodsPerYear, uifBaseEarlierThisMonth, extras));
        payslip.applyComponents(extras.extraEarnings(), extras.deductions());
    }

    /**
     * The year's payroll size for the SDL threshold: every active employee's pay per period times the periods a year of their
     * own pay group. {@code periodsOf} gives that count for a group id (null = the default monthly payroll).
     */
    public BigDecimal annualPayroll(java.util.List<PayEmployee> activeEmployees, java.util.function.Function<java.util.UUID, Integer> periodsOf) {
        return annualPayroll(activeEmployees, periodsOf, java.util.Map.of());
    }

    /** As above, adding each employee's recurring taxable extras (per pay period) to their pay. */
    public BigDecimal annualPayroll(java.util.List<PayEmployee> activeEmployees, java.util.function.Function<java.util.UUID, Integer> periodsOf,
                                    java.util.Map<java.util.UUID, BigDecimal> recurringTaxablePerPeriod) {
        BigDecimal total = BigDecimal.ZERO;
        for (PayEmployee e : activeEmployees) {
            int periods = e.getPayGroupId() == null ? 12 : periodsOf.apply(e.getPayGroupId());
            BigDecimal pay = e.getGrossSalary().add(recurringTaxablePerPeriod.getOrDefault(e.getId(), BigDecimal.ZERO));
            total = total.add(pay.multiply(BigDecimal.valueOf(periods)));
        }
        return total;
    }

    /** Monthly pay: the amounts on the employee are a month's pay. */
    public PayrollResult calculate(PayEmployee employee, StatutoryYearRules rules, BigDecimal annualPayroll) {
        return calculate(employee, rules, annualPayroll, 12, BigDecimal.ZERO);
    }

    public PayrollResult calculate(PayEmployee employee, StatutoryYearRules rules, BigDecimal annualPayroll,
                                   int periodsPerYear, BigDecimal uifBaseEarlierThisMonth) {
        return calculate(employee, rules, annualPayroll, periodsPerYear, uifBaseEarlierThisMonth, PayComponentRules.Totals.NONE);
    }

    /**
     * Pay for one period of a pay group. The amounts on the employee are what that employee gets <em>per pay period of their group</em>
     * (a week's pay for a weekly group). {@code uifBaseEarlierThisMonth} is what UIF was already charged on in other runs of the same
     * calendar month; it only matters when there is more than one run a month.
     */
    public PayrollResult calculate(PayEmployee employee, StatutoryYearRules rules, BigDecimal annualPayroll,
                                   int periodsPerYear, BigDecimal uifBaseEarlierThisMonth, PayComponentRules.Totals extras) {
        SarsPayrollResult r = SarsPayeCalculator.calculate(inputs(employee, annualPayroll, extras, extras.bonus()),
                rules, periodsPerYear, uifBaseEarlierThisMonth);

        log.debug("Payroll bureau employee={} year={} taxable={} paye={} uif={} sdl={}",
                employee.getId(), rules.taxYear(), r.taxableIncome(), r.payeAmount(), r.uifEmployee(), r.sdlAmount());

        return new PayrollResult(
                employee.getGrossSalary(), r.travelAllowance(), r.medicalAid(), r.pension(),
                r.payeAmount(), r.uifEmployee(), r.uifEmployer(), r.sdlAmount(),
                r.taxableIncome(), r.taxYear());
    }

    /** Taxable extras join the period's regular pay (annualised, liable for UIF and SDL); a bonus is taxed by the bonus method. */
    private SarsPayeCalculator.Inputs inputs(PayEmployee employee, BigDecimal annualPayroll, PayComponentRules.Totals extras, BigDecimal irregular) {
        return new SarsPayeCalculator.Inputs(
                employee.getGrossSalary().add(extras.taxable()), employee.getTravelAllowance(), employee.getPensionContribution(),
                employee.getMedicalAidContribution(), employee.getDateOfBirth(), medicalMembers(employee), annualPayroll,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, irregular);
    }

    /** The year to date before this period, for the averaging method: regular taxable pay and PAYE so far, and the periods this period makes. */
    public record Prior(BigDecimal taxable, BigDecimal paye, int periods) {}

    /**
     * @param regularTaxable this period's regular taxable pay, kept on the payslip for the next period's year to date
     * @param regularPaye    the PAYE on regular pay this period, as the method used worked it
     * @param periodicPaye   what the periodic method gives for regular pay, to show the difference
     */
    public record Calc(PayrollResult result, BigDecimal regularTaxable, BigDecimal regularPaye, BigDecimal periodicPaye) {}

    /**
     * As {@link #calculate(PayEmployee, StatutoryYearRules, BigDecimal, int, BigDecimal, PayComponentRules.Totals)}, and with a {@code prior}
     * also replaces the PAYE on regular pay by the year-to-date averaging method. The tax on a bonus is the extra tax the year bears either way.
     */
    public Calc calculate(PayEmployee employee, StatutoryYearRules rules, BigDecimal annualPayroll, int periodsPerYear,
                          BigDecimal uifBaseEarlierThisMonth, PayComponentRules.Totals extras, Prior prior) {
        PayrollResult full = calculate(employee, rules, annualPayroll, periodsPerYear, uifBaseEarlierThisMonth, extras);
        SarsPayrollResult regular = SarsPayeCalculator.calculate(inputs(employee, annualPayroll, extras, BigDecimal.ZERO), rules, periodsPerYear, uifBaseEarlierThisMonth);
        BigDecimal periodTaxable = regular.taxableIncome().divide(BigDecimal.valueOf(periodsPerYear), 2, java.math.RoundingMode.HALF_UP);
        BigDecimal periodic = regular.payeAmount();
        if (prior == null) return new Calc(full, periodTaxable, periodic, periodic);

        java.util.function.UnaryOperator<BigDecimal> annualTax = annual -> SarsPayeCalculator.annualPaye(annual,
                regular.primaryRebate(), regular.secondaryRebate(), regular.tertiaryRebate(), regular.medicalTaxCredit(), rules);
        BigDecimal averaged = PayeAveragingRules.paye(periodTaxable, prior.taxable(), prior.paye(), prior.periods(), periodsPerYear, annualTax);
        BigDecimal bonusTax = PayeAveragingRules.annualPaymentTax(periodTaxable, prior.taxable(), prior.periods(), periodsPerYear, extras.bonus(), annualTax);
        PayrollResult result = new PayrollResult(full.monthlySalary(), full.travelAllowance(), full.medicalAid(), full.pension(),
                averaged.add(bonusTax), full.uifEmployee(), full.uifEmployer(), full.sdlAmount(), full.taxableIncome(), full.taxYear());
        return new Calc(result, periodTaxable, averaged, periodic);
    }
}
