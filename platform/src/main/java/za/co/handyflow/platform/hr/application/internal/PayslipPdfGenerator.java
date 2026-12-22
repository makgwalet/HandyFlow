package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Item;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.hr.domain.model.HrPayslip;
import za.co.handyflow.platform.hr.domain.model.OvertimeDetailRules;
import za.co.handyflow.platform.hr.dto.LeaveBalanceResponse;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The payslip PDF, printed through the shared HTML renderer with the tenant's branding. The layout is {@link PayslipDocument};
 * this class turns the entities into its already formatted {@link PayslipDocument.Print}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayslipPdfGenerator {

    private final DocumentRenderer renderer;
    private final HrDocumentContext context;
    /** Optional so older constructions still work; without it the overtime line shows the amount only, as before. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    za.co.handyflow.platform.hr.domain.repository.HrOvertimeClaimRepository overtimeClaims;

    /**
     * @param leave     the employee's leave balances to print, or an empty list to leave the panel out
     * @param leaveAsAt the day the balances were read
     */
    public byte[] generate(TenantId tenantId, HrPayslip payslip, HrEmployee employee, HrPayRun payRun,
                           List<LeaveBalanceResponse> leave, LocalDate leaveAsAt) {
        HrDocumentContext.Context ctx = context.of(tenantId);
        String html = PayslipDocument.html(print(payslip, employee, payRun, leave, leaveAsAt, overtimeDetail(tenantId, payslip, payRun)), ctx.brand(), ctx.employer());
        byte[] pdf = renderer.pdf("hr-document", Map.of("html", html));
        log.info("Generated payslip PDF employee={} run={} bytes={}", employee.getEmployeeNumber(), payRun.getPayRunNumber(), pdf.length);
        return pdf;
    }

    /** The time and rate behind the overtime amount, or null when there is no overtime, no way to look, or the claims do not add up to it. */
    private String overtimeDetail(TenantId tenantId, HrPayslip p, HrPayRun run) {
        if (overtimeClaims == null || p.getOvertimeAmount() == null || p.getOvertimeAmount().signum() <= 0) return null;
        List<OvertimeDetailRules.Claim> claims = overtimeClaims.takenByFor(tenantId, run.getId(), p.getEmployeeId()).stream()
                .map(c -> new OvertimeDetailRules.Claim(c.getKind(), c.getMinutes(), c.getMultiplier(), c.getAmount())).toList();
        return OvertimeDetailRules.detail(claims, p.getOvertimeAmount());
    }

    static PayslipDocument.Print print(HrPayslip p, HrEmployee e, HrPayRun run, List<LeaveBalanceResponse> leave, LocalDate leaveAsAt) {
        return print(p, e, run, leave, leaveAsAt, null);
    }

    static PayslipDocument.Print print(HrPayslip p, HrEmployee e, HrPayRun run, List<LeaveBalanceResponse> leave, LocalDate leaveAsAt, String overtimeDetail) {
        List<Item> earnings = new ArrayList<>();
        earnings.add(new Item("Basic salary", basicDetail(p), n(p.getGrossSalary())));
        add(earnings, "Overtime", overtimeDetail, p.getOvertimeAmount());
        add(earnings, "Bonus", null, p.getBonusAmount());
        add(earnings, "Back pay", "Owed for an earlier period", p.getBackPayAmount());
        add(earnings, "Pay in place of notice", null, p.getNoticePayAmount());
        add(earnings, "Annual leave paid out", positive(p.getLeavePayoutDays()) ? DocumentFormat.qty(p.getLeavePayoutDays()) + " days" : null, p.getLeavePayoutAmount());
        add(earnings, "Severance pay", present(p.getSeveranceDirective()) ? "SARS directive " + p.getSeveranceDirective() : null, p.getSeveranceAmount());
        add(earnings, "Travel allowance", null, p.getTravelAllowance());
        add(earnings, "Other earnings", "Regular allowances", p.getOtherEarnings());

        List<Item> deductions = new ArrayList<>();
        deductions.add(new Item("PAYE (income tax)", n(p.getPayeAmount())));
        deductions.add(new Item("UIF (employee 1%)", n(p.getUifEmployee())));
        add(deductions, "Retirement fund", null, p.getPension());
        add(deductions, "Medical aid", null, p.getMedicalAid());
        BigDecimal agreed = z(p.getAgreedDeductions());
        add(deductions, "Overpayment recovered", "Taken from net pay, after tax", z(p.getOtherDeductions()).subtract(agreed));
        add(deductions, "Agreed deductions", "Loans, dues and orders; taken from net pay, after tax", agreed);
        add(deductions, "Tax on severance", present(p.getSeveranceDirective()) ? "SARS directive " + p.getSeveranceDirective() : null, p.getSeveranceTax());

        List<Item> employer = new ArrayList<>();
        employer.add(new Item("UIF (employer 1%)", n(p.getUifEmployer())));
        add(employer, "SDL (1%)", null, p.getSdlAmount());
        add(employer, "Medical aid", null, p.getEmployerMedical());
        add(employer, "Retirement fund", null, p.getEmployerRetirement());
        BigDecimal cost = z(p.getTotalEarnings()).add(z(p.getUifEmployer())).add(z(p.getSdlAmount()))
                .add(z(p.getEmployerMedical())).add(z(p.getEmployerRetirement()));

        List<Item> benefits = new ArrayList<>();
        add(benefits, "Employer medical aid contribution", null, p.getEmployerMedical());
        add(benefits, "Employer retirement fund contribution", null, p.getEmployerRetirement());
        add(benefits, "Other taxable benefits", null, p.getOtherFringe());

        List<Item> ytd = List.of(new Item("Earnings", DocumentFormat.money(p.getYtdGross())),
                new Item("PAYE", DocumentFormat.money(p.getYtdPaye())), new Item("UIF", DocumentFormat.money(p.getYtdUif())));

        List<Item> tax = new ArrayList<>();
        if (p.getTaxableIncome() != null) {
            tax.add(new Item("Taxable income, annualised", DocumentFormat.money(p.getTaxableIncome())));
            if (p.getTaxBeforeRebate() != null) tax.add(new Item("Tax on it for the year, before rebates", DocumentFormat.money(p.getTaxBeforeRebate())));
            if (positive(p.getPrimaryRebate())) tax.add(new Item("Primary rebate for the year", "− " + DocumentFormat.money(p.getPrimaryRebate())));
            if (positive(p.getMedicalTaxCredit())) tax.add(new Item("Medical tax credit this month", "− " + DocumentFormat.money(p.getMedicalTaxCredit())));
        }

        List<Item> leaveRows = new ArrayList<>();
        if (leave != null) for (LeaveBalanceResponse b : leave) {
            String label = switch (b.leaveType() == null ? "" : b.leaveType()) {
                case "ANNUAL" -> "Annual leave";
                case "SICK" -> "Sick leave (cycle)";
                case "FAMILY_RESPONSIBILITY" -> "Family responsibility";
                default -> null;
            };
            if (label != null && b.availableDays() != null) leaveRows.add(new Item(label, DocumentFormat.qty(b.availableDays()) + " days"));
        }

        List<String> notes = new ArrayList<>();
        if (positive(p.getSeveranceAmount()))
            notes.add("Severance is taxed as SARS directive " + (present(p.getSeveranceDirective()) ? p.getSeveranceDirective() : "") + " says, not with the monthly PAYE.");
        if (p.isFinalPay()) notes.add("This is the final pay. Any annual leave still owing is paid out above.");

        boolean finalPay = p.isFinalPay();
        return new PayslipDocument.Print(run.getPayRunNumber(), run.getPeriodStart(), run.getPeriodEnd(), run.getPayDate(), run.getStatus(), p.getTaxYear(),
                e.getFullName(), e.getEmployeeNumber(), e.getJobTitle(), e.getDepartment(),
                present(e.getIdNumber()) ? HrDocumentKit.maskId(e.getIdNumber()) : HrDocumentKit.maskTail(e.getPassportNumber()),
                HrDocumentKit.maskTail(e.getTaxNumber()), frequency(e.getPayFrequency()), e.getStartDate(), finalPay ? e.getEndDate() : null,
                present(e.getBankAccountNumber()) ? (present(e.getBankName()) ? e.getBankName().trim() + "  " : "") + HrDocumentKit.maskTail(e.getBankAccountNumber()) : null,
                finalPay,
                earnings, DocumentFormat.money(p.getTotalEarnings()),
                deductions, DocumentFormat.money(p.getTotalDeductions()),
                DocumentFormat.money(p.getNetPay()),
                employer, DocumentFormat.money(cost),
                benefits, ytd, tax, leaveRows, leaveRows.isEmpty() ? null : leaveAsAt, notes);
    }

    /** "16 of 22 days, 2 unpaid" when the period was not paid in full; null otherwise. */
    static String basicDetail(HrPayslip p) {
        if (p.getDaysInPeriod() == null || p.getDaysPaid() == null || p.getDaysInPeriod() == 0) return null;
        if (p.getDaysPaid().compareTo(BigDecimal.valueOf(p.getDaysInPeriod())) == 0) return null;
        String d = DocumentFormat.qty(p.getDaysPaid()) + " of " + p.getDaysInPeriod() + " working days";
        if (positive(p.getUnpaidLeaveDays())) d += ", " + DocumentFormat.qty(p.getUnpaidLeaveDays()) + " unpaid leave";
        return d;
    }

    static String frequency(String f) {
        return switch (f == null ? "MONTHLY" : f) {
            case "WEEKLY" -> "Weekly";
            case "FORTNIGHTLY", "BI_WEEKLY" -> "Fortnightly";
            default -> "Monthly";
        };
    }

    private static void add(List<Item> rows, String label, String detail, BigDecimal amount) {
        if (positive(amount)) rows.add(new Item(label, detail, n(amount)));
    }

    private static String n(BigDecimal v) { return DocumentFormat.number(v, 2); }
    private static BigDecimal z(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static boolean positive(BigDecimal v) { return v != null && v.signum() > 0; }
    private static boolean present(String s) { return s != null && !s.isBlank(); }
}
