package za.co.handyflow.platform.hr.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "hr_payslips")
@Getter
@NoArgsConstructor
public class HrPayslip {

    @Id UUID id;
    @Column(name = "tenant_id")    UUID tenantId;
    @Column(name = "pay_run_id")   UUID payRunId;
    @Column(name = "employee_id")  UUID employeeId;
    @Column(name = "gross_salary")      BigDecimal grossSalary;
    @Column(name = "overtime_amount")   BigDecimal overtimeAmount  = BigDecimal.ZERO;
    @Column(name = "bonus_amount")      BigDecimal bonusAmount     = BigDecimal.ZERO;
    /** Money owed for an earlier period, paid this month. Part of the total earnings. */
    @Column(name = "back_pay_amount")   BigDecimal backPayAmount   = BigDecimal.ZERO;
    /** Pay in place of notice, paid with the last pay. Part of the total earnings. */
    @Column(name = "notice_pay_amount") BigDecimal noticePayAmount = BigDecimal.ZERO;
    /** Severance on retrenchment: a lump sum taxed as the SARS directive says, not by the monthly PAYE. Part of the total earnings. */
    @Column(name = "severance_amount")  BigDecimal severanceAmount = BigDecimal.ZERO;
    /** The tax the directive asks to be withheld on the severance. Part of the total deductions and of the PAYE on the EMP201. */
    @Column(name = "severance_tax")     BigDecimal severanceTax    = BigDecimal.ZERO;
    @Column(name = "severance_directive") String severanceDirective;
    @Column(name = "travel_allowance")  BigDecimal travelAllowance = BigDecimal.ZERO;
    @Column(name = "other_earnings")    BigDecimal otherEarnings   = BigDecimal.ZERO;
    @Column(name = "total_earnings")    BigDecimal totalEarnings;
    @Column(name = "paye_amount")       BigDecimal payeAmount      = BigDecimal.ZERO;
    @Column(name = "uif_employee")      BigDecimal uifEmployee     = BigDecimal.ZERO;
    @Column(name = "medical_aid")       BigDecimal medicalAid      = BigDecimal.ZERO;
    @Column(name = "pension")           BigDecimal pension         = BigDecimal.ZERO;
    @Column(name = "other_deductions")  BigDecimal otherDeductions = BigDecimal.ZERO;
    @Column(name = "total_deductions")  BigDecimal totalDeductions;
    /** The part of {@code otherDeductions} that is agreed deductions (loans, dues, orders); the rest is recovery of overpayments. */
    @Column(name = "agreed_deductions") BigDecimal agreedDeductions = BigDecimal.ZERO;
    @Column(name = "uif_employer")      BigDecimal uifEmployer     = BigDecimal.ZERO;
    /** The remuneration UIF was worked out on (after the monthly ceiling), for the UIF declaration. Empty on payslips made before it was kept. */
    @Column(name = "uif_base")          BigDecimal uifBase;
    @Column(name = "sdl_amount")        BigDecimal sdlAmount       = BigDecimal.ZERO;
    @Column(name = "net_pay")           BigDecimal netPay;
    @Column(name = "ytd_gross")         BigDecimal ytdGross        = BigDecimal.ZERO;
    @Column(name = "ytd_paye")          BigDecimal ytdPaye         = BigDecimal.ZERO;
    @Column(name = "ytd_uif")           BigDecimal ytdUif          = BigDecimal.ZERO;
    @Column(name = "taxable_income")    BigDecimal taxableIncome;
    @Column(name = "tax_before_rebate") BigDecimal taxBeforeRebate;
    @Column(name = "primary_rebate")    BigDecimal primaryRebate;
    @Column(name = "tax_year")          Integer taxYear;
    /** The month's regular taxable pay and the PAYE on it, for the year-to-date of the averaging method. */
    /** The employment tax incentive worked out for this payslip and the qualifying month (1 to 24) it is. */
    @Column(name = "eti_amount")        BigDecimal etiAmount = BigDecimal.ZERO;
    @Column(name = "eti_month")         Integer etiMonth;
    @Column(name = "regular_taxable")   BigDecimal regularTaxable;
    @Column(name = "paye_regular")      BigDecimal payeRegular;
    /** The medical tax credit actually taken off the month's PAYE. Null on payslips made before it was recorded. */
    @Column(name = "medical_tax_credit") BigDecimal medicalTaxCredit;
    /** Working days in the pay period and the days paid. Empty on payslips made before part-period pay existed, which were paid in full. */
    @Column(name = "days_in_period") @JdbcTypeCode(SqlTypes.SMALLINT) Integer daysInPeriod;
    @Column(name = "days_paid")            BigDecimal daysPaid;
    /** Salary not paid because the employee joined or left part way through the period. Already taken off the gross salary. */
    @Column(name = "proration_amount")     BigDecimal prorationAmount    = BigDecimal.ZERO;
    @Column(name = "unpaid_leave_days")    BigDecimal unpaidLeaveDays    = BigDecimal.ZERO;
    /** Salary not paid for approved unpaid leave. Already taken off the gross salary. */
    @Column(name = "unpaid_leave_amount")  BigDecimal unpaidLeaveAmount  = BigDecimal.ZERO;
    @Column(name = "leave_payout_days")    BigDecimal leavePayoutDays    = BigDecimal.ZERO;
    /** Annual leave paid out on the last pay. Part of the total earnings. */
    @Column(name = "leave_payout_amount")  BigDecimal leavePayoutAmount  = BigDecimal.ZERO;
    @Column(name = "final_pay")            boolean finalPay;
    /** Taxable benefits for the month that were not paid in cash. They raise the income PAYE is worked out on; they are not in the earnings. */
    @Column(name = "employer_medical")     BigDecimal employerMedical    = BigDecimal.ZERO;
    @Column(name = "employer_retirement")  BigDecimal employerRetirement = BigDecimal.ZERO;
    @Column(name = "other_fringe")         BigDecimal otherFringe        = BigDecimal.ZERO;
    @Column(name = "created_at")        Instant createdAt;

    public static HrPayslip create(TenantId tenantId, UUID payRunId,
                                   UUID employeeId, BigDecimal grossSalary,
                                   BigDecimal travelAllowance,
                                   BigDecimal medicalAid, BigDecimal pension) {
        HrPayslip p = new HrPayslip();
        p.id              = UUID.randomUUID();
        p.tenantId        = tenantId.getValue();
        p.payRunId        = payRunId;
        p.employeeId      = employeeId;
        p.grossSalary     = grossSalary;
        p.overtimeAmount  = BigDecimal.ZERO;
        p.bonusAmount     = BigDecimal.ZERO;
        p.backPayAmount   = BigDecimal.ZERO;
        p.noticePayAmount = BigDecimal.ZERO;
        p.severanceAmount = BigDecimal.ZERO;
        p.severanceTax    = BigDecimal.ZERO;
        p.travelAllowance = travelAllowance != null ? travelAllowance : BigDecimal.ZERO;
        p.otherEarnings   = BigDecimal.ZERO;
        p.medicalAid      = medicalAid != null ? medicalAid : BigDecimal.ZERO;
        p.pension         = pension    != null ? pension    : BigDecimal.ZERO;
        p.otherDeductions = BigDecimal.ZERO;
        p.ytdGross        = BigDecimal.ZERO;
        p.ytdPaye         = BigDecimal.ZERO;
        p.ytdUif          = BigDecimal.ZERO;
        p.createdAt       = Instant.now();
        return p;
    }

    /** What the gross salary was worked out from. Set before the calculations are applied. */
    public void setPeriodPay(int daysInPeriod, BigDecimal daysPaid, BigDecimal prorationAmount, BigDecimal unpaidLeaveDays, BigDecimal unpaidLeaveAmount) {
        this.daysInPeriod = daysInPeriod;
        this.daysPaid = daysPaid;
        this.prorationAmount = prorationAmount;
        this.unpaidLeaveDays = unpaidLeaveDays;
        this.unpaidLeaveAmount = unpaidLeaveAmount;
    }

    /** Annual leave paid out on the last pay. Set before the calculations are applied, which add it to the earnings. */
    public void setLeavePayout(BigDecimal days, BigDecimal amount) {
        this.leavePayoutDays = days == null ? BigDecimal.ZERO : days;
        this.leavePayoutAmount = amount == null ? BigDecimal.ZERO : amount;
    }

    public void markFinalPay() { this.finalPay = true; }

    /** What the employer paid towards medical aid and a retirement fund this month, and other taxable benefits. Set before the calculations are applied. */
    public void setBenefits(BigDecimal employerMedical, BigDecimal employerRetirement, BigDecimal otherFringe) {
        this.employerMedical = employerMedical == null ? BigDecimal.ZERO : employerMedical;
        this.employerRetirement = employerRetirement == null ? BigDecimal.ZERO : employerRetirement;
        this.otherFringe = otherFringe == null ? BigDecimal.ZERO : otherFringe;
    }

    public void setMedicalTaxCredit(BigDecimal credit) { this.medicalTaxCredit = credit; }

    /** A bonus and back pay paid this month. Set before the calculations are applied, which add them to the earnings. */
    public void setBonusAndBackPay(BigDecimal bonus, BigDecimal backPay) {
        this.bonusAmount = bonus == null ? BigDecimal.ZERO : bonus;
        this.backPayAmount = backPay == null ? BigDecimal.ZERO : backPay;
    }

    /** Pay in place of notice paid this month. Set before the calculations are applied, which add it to the earnings. */
    public void setNoticePay(BigDecimal amount) { this.noticePayAmount = amount == null ? BigDecimal.ZERO : amount; }

    /** Severance and the directed tax on it. Set before the calculations are applied, which add them to the earnings and deductions. */
    public void setSeverance(BigDecimal amount, BigDecimal tax, String directive) {
        this.severanceAmount = amount == null ? BigDecimal.ZERO : amount;
        this.severanceTax = tax == null ? BigDecimal.ZERO : tax;
        this.severanceDirective = directive;
    }

    /** Overpayments recovered from this month's net pay, after tax. Called after the calculations; they change neither tax nor earnings. */
    public void recover(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return;
        this.otherDeductions = otherDeductions.add(amount);
        this.totalDeductions = totalDeductions.add(amount);
        this.netPay = netPay.subtract(amount);
    }

    /** Recurring taxable allowances paid this month, shown as other earnings. Set before the calculations are applied, which add it to the earnings. */
    public void setRecurringEarnings(BigDecimal amount) { this.otherEarnings = amount == null ? BigDecimal.ZERO : amount; }

    /** Agreed deductions (loan, dues, order) taken from this month's net pay, after tax. They change neither tax nor earnings. */
    public void deductAgreed(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return;
        this.agreedDeductions = (agreedDeductions == null ? BigDecimal.ZERO : agreedDeductions).add(amount);
        this.otherDeductions = otherDeductions.add(amount);
        this.totalDeductions = totalDeductions.add(amount);
        this.netPay = netPay.subtract(amount);
    }

    /** Approved overtime for the month. Set before the calculations are applied, which add it to the earnings. */
    public void setOvertimeAmount(BigDecimal amount) { this.overtimeAmount = amount == null ? BigDecimal.ZERO : amount; }

    public void applyCalculations(BigDecimal payeAmount, BigDecimal uifEmployee,
                                  BigDecimal uifEmployer, BigDecimal sdlAmount,
                                  BigDecimal taxableIncome, BigDecimal taxBeforeRebate,
                                  BigDecimal primaryRebate, int taxYear) {
        this.payeAmount      = payeAmount;
        this.uifEmployee     = uifEmployee;
        this.uifEmployer     = uifEmployer;
        this.sdlAmount       = sdlAmount;
        this.taxableIncome   = taxableIncome;
        this.taxBeforeRebate = taxBeforeRebate;
        this.primaryRebate   = primaryRebate;
        this.taxYear         = taxYear;

        this.totalEarnings = grossSalary
                .add(overtimeAmount).add(bonusAmount).add(backPayAmount).add(noticePayAmount)
                .add(travelAllowance).add(otherEarnings).add(leavePayoutAmount).add(severanceAmount);

        this.totalDeductions = payeAmount
                .add(uifEmployee).add(medicalAid)
                .add(pension).add(otherDeductions).add(severanceTax);

        this.netPay = totalEarnings.subtract(totalDeductions);
    }

    // ── YTD setters — required by PayrollService.processPayRun() ─────────────
    // These replace the reflection-based field setting that was silently failing.
    // @Getter is class-level; setters must be explicit for the fields that need them.

    public void setEti(BigDecimal amount, Integer month) { this.etiAmount = amount == null ? BigDecimal.ZERO : amount; this.etiMonth = month; }
    public void setRegular(BigDecimal regularTaxable, BigDecimal payeRegular) { this.regularTaxable = regularTaxable; this.payeRegular = payeRegular; }
    public void setYtdGross(BigDecimal ytdGross) { this.ytdGross = ytdGross; }
    public void setYtdPaye(BigDecimal ytdPaye)   { this.ytdPaye  = ytdPaye;  }
    public void setYtdUif(BigDecimal ytdUif)     { this.ytdUif   = ytdUif;   }
    public void setUifBase(BigDecimal uifBase)   { this.uifBase  = uifBase;  }
}
