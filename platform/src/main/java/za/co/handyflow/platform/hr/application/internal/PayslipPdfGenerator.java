package za.co.handyflow.platform.hr.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.hr.domain.model.HrPayslip;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static za.co.handyflow.platform.hr.application.internal.HrPdfHtml.esc;

/**
 * A payslip as a PDF. The layout and wording are carried over from the earlier version; only the way it is printed changed. The ID number and
 * bank account are masked, as before.
 */
@Slf4j
@Component
public class PayslipPdfGenerator {

    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMMM yyyy").withZone(SAST);

    private static final String CSS = """
            body { font-size: 10pt; }
            .co { font-size: 20pt; font-weight: 700; color: #1B3A6B; } .vat { font-size: 9pt; color: #64748B; margin-top: 2pt; }
            .ps { font-size: 22pt; font-weight: 700; color: #0D9488; text-align: right; } .rn { font-size: 11pt; color: #64748B; text-align: right; margin-top: 2pt; }
            .pd { font-size: 10pt; text-align: right; margin-top: 2pt; } .per { font-size: 9pt; color: #64748B; text-align: right; }
            .div1 { border-bottom: 2pt solid #1B3A6B; margin: 8pt 0; height: 0; } .div2 { border-bottom: 1pt solid #F8FAFC; margin: 8pt 0; height: 0; }
            .st { font-size: 9pt; font-weight: 700; color: #64748B; letter-spacing: 0.8pt; text-transform: uppercase; }
            .info td { background: #F8FAFC; padding: 8pt; width: 33.33%; border: 3pt solid #FFFFFF; }
            .info .k { font-size: 8pt; font-weight: 700; color: #64748B; } .info .v { font-size: 11pt; margin-top: 1pt; }
            .two > tbody > tr > td { width: 50%; }
            .amt th { background: #1E293B; color: #FFFFFF; font-size: 9pt; padding: 5pt; }
            .amt td { padding: 5pt; font-size: 10pt; }
            .amt tr.tot td { background: #F8FAFC; padding: 6pt; font-weight: 700; }
            .amt tr.tot.earn td { border-top: 1pt solid #0D9488; color: #0D9488; } .amt tr.tot.ded td { border-top: 1pt solid #DC2626; color: #DC2626; }
            .amt tr.tot td.l { color: #0F172A; }
            .net { background: #0D9488; color: #FFFFFF; } .net td { padding: 16pt; } .net .a { text-align: right; font-size: 22pt; font-weight: 700; } .net .t { font-size: 13pt; font-weight: 700; } .net .s { font-size: 9pt; color: #E1F5EE; }
            .box3 td { padding: 10pt; width: 33.33%; border: 3pt solid #FFFFFF; } .ytd td { background: #F8FAFC; } .emp td { background: #EFF6FF; }
            .box3 .k { font-size: 9pt; font-weight: 700; color: #64748B; } .ytd .v { font-size: 13pt; font-weight: 700; color: #1B3A6B; margin-top: 3pt; } .emp .v { font-size: 12pt; font-weight: 700; color: #1D4ED8; margin-top: 3pt; }
            .tax td { padding: 6pt; font-size: 9pt; width: 25%; } .tax tr.a td { background: #F8FAFC; } .tax td.k { color: #64748B; } .tax td.v { text-align: right; font-weight: 700; }
            .note { font-size: 8pt; margin-top: 8pt; }
            .legal { font-size: 8pt; color: #64748B; font-style: italic; margin-top: 16pt; padding-top: 8pt; border-top: 1pt solid #F8FAFC; }
            """;

    public byte[] generate(HrPayslip payslip, HrEmployee employee,
                           HrPayRun payRun, String tenantName,
                           String tenantVat) {
        try {
            byte[] pdf = renderer.print(html(payslip, employee, payRun, tenantName, tenantVat));
            log.info("Generated payslip PDF for employee={} run={}", employee.getEmployeeNumber(), payRun.getPayRunNumber());
            return pdf;
        } catch (Exception e) {
            log.error("Payslip PDF generation failed: {}", e.getMessage());
            throw new RuntimeException("Failed to generate payslip PDF", e);
        }
    }

    /** The finished HTML of a payslip, with every value escaped. */
    String html(HrPayslip p, HrEmployee emp, HrPayRun run, String tenantName, String tenantVat) {
        NumberFormat zar = money();
        StringBuilder b = new StringBuilder();

        // Header
        b.append("<table><tr><td style=\"width:54%\"><div class=\"co\">").append(esc(tenantName)).append("</div>");
        if (tenantVat != null && !tenantVat.isBlank()) b.append("<div class=\"vat\">VAT No: ").append(esc(tenantVat)).append("</div>");
        b.append("</td><td style=\"width:46%\"><div class=\"ps\">PAYSLIP</div><div class=\"rn\">").append(esc(run.getPayRunNumber())).append("</div>")
                .append("<div class=\"pd\">Pay date: ").append(esc(DATE_FMT.format(run.getPayDate().atStartOfDay(SAST)))).append("</div>")
                .append("<div class=\"per\">Period: ").append(esc(run.getPeriodStart() + " to " + run.getPeriodEnd())).append("</div></td></tr></table>");
        b.append("<div class=\"div1\"></div>");

        // Employee
        b.append("<div class=\"st\">EMPLOYEE DETAILS</div><table class=\"info\" style=\"margin-top:6pt\">");
        String[][] info = {
                {"Full name", emp.getFullName()}, {"Employee number", emp.getEmployeeNumber()},
                {"ID number", emp.getIdNumber() != null ? HrPdfHtml.maskId(emp.getIdNumber()) : "—"},
                {"Tax number", emp.getTaxNumber() != null ? emp.getTaxNumber() : "—"},
                {"Job title", emp.getJobTitle() != null ? emp.getJobTitle() : "—"},
                {"Department", emp.getDepartment() != null ? emp.getDepartment() : "—"},
                {"Employment type", emp.getEmploymentType()},
                {"Bank account", emp.getBankAccountNumber() != null ? HrPdfHtml.maskBankAccount(emp.getBankAccountNumber()) : "—"},
                {"Pay frequency", emp.getPayFrequency()}};
        for (int i = 0; i < info.length; i++) {
            if (i % 3 == 0) b.append("<tr>");
            b.append("<td><div class=\"k\">").append(esc(info[i][0])).append("</div><div class=\"v\">").append(esc(info[i][1] != null ? info[i][1] : "—")).append("</div></td>");
            if (i % 3 == 2) b.append("</tr>");
        }
        b.append("</table><div class=\"div2\"></div>");

        // Earnings and deductions
        List<Object[]> earnings = new ArrayList<>();
        earnings.add(new Object[]{basicLabel(p), p.getGrossSalary()});
        earnings.add(new Object[]{"Travel allowance", p.getTravelAllowance()});
        earnings.add(new Object[]{"Overtime", p.getOvertimeAmount()});
        if (positive(p.getLeavePayoutAmount()))
            earnings.add(new Object[]{"Annual leave paid out (" + p.getLeavePayoutDays().stripTrailingZeros().toPlainString() + " days)", p.getLeavePayoutAmount()});
        earnings.add(new Object[]{"Bonus", p.getBonusAmount()});
        if (positive(p.getBackPayAmount())) earnings.add(new Object[]{"Back pay (arrears)", p.getBackPayAmount()});
        if (positive(p.getNoticePayAmount())) earnings.add(new Object[]{"Pay in place of notice", p.getNoticePayAmount()});
        if (positive(p.getSeveranceAmount())) earnings.add(new Object[]{"Severance pay", p.getSeveranceAmount()});
        earnings.add(new Object[]{"Other earnings", p.getOtherEarnings()});

        List<Object[]> deductions = new ArrayList<>(List.of(
                new Object[]{"PAYE (Income tax)", p.getPayeAmount()}, new Object[]{"UIF (Employee)", p.getUifEmployee()},
                new Object[]{"Medical aid", p.getMedicalAid()}, new Object[]{"Pension fund", p.getPension()},
                new Object[]{"Other deductions", p.getOtherDeductions()}));
        if (positive(p.getSeveranceTax())) deductions.add(new Object[]{"Tax on severance (SARS directive)", p.getSeveranceTax()});

        b.append("<table class=\"two\" style=\"margin-top:14pt\"><tr><td style=\"padding-right:8pt\"><div class=\"st\">EARNINGS</div>")
                .append(amountTable(earnings, "Total earnings", fmt(zar, p.getTotalEarnings()), "earn", zar))
                .append("</td><td style=\"padding-left:8pt\"><div class=\"st\">DEDUCTIONS</div>")
                .append(amountTable(deductions, "Total deductions", fmt(zar, p.getTotalDeductions()), "ded", zar))
                .append("</td></tr></table>");

        List<String> benefits = new ArrayList<>();
        if (positive(p.getEmployerMedical())) benefits.add("Employer medical aid contribution " + fmt(zar, p.getEmployerMedical()));
        if (positive(p.getEmployerRetirement())) benefits.add("Employer retirement fund contribution " + fmt(zar, p.getEmployerRetirement()));
        if (positive(p.getOtherFringe())) benefits.add("Other taxable benefits " + fmt(zar, p.getOtherFringe()));
        if (positive(p.getSeveranceAmount()) && p.getSeveranceDirective() != null)
            b.append("<div class=\"note\">").append(esc("Severance is taxed as SARS directive " + p.getSeveranceDirective() + " says, not with the monthly PAYE.")).append("</div>");
        if (!benefits.isEmpty())
            b.append("<div class=\"note\">").append(esc("Taxable benefits this month, not paid in cash but included in the income your tax is worked out on: "
                    + String.join("; ", benefits) + ".")).append("</div>");

        // Net pay
        b.append("<table class=\"net\" style=\"margin-top:16pt;margin-bottom:4pt\"><tr><td style=\"width:50%\"><div class=\"t\">NET PAY</div><div class=\"s\">Amount paid to employee</div></td>")
                .append("<td class=\"a\" style=\"width:50%\">R ").append(esc(fmt(zar, p.getNetPay()))).append("</td></tr></table>");

        // Year to date
        b.append("<div class=\"st\" style=\"margin-top:16pt\">YEAR-TO-DATE TOTALS</div><table class=\"box3 ytd\" style=\"margin-top:6pt\"><tr>")
                .append(box("YTD Gross earnings", "R " + fmt(zar, p.getYtdGross())))
                .append(box("YTD PAYE paid", "R " + fmt(zar, p.getYtdPaye())))
                .append(box("YTD UIF paid", "R " + fmt(zar, p.getYtdUif())))
                .append("</tr></table>");

        // Employer contributions
        b.append("<div class=\"st\" style=\"margin-top:14pt\">EMPLOYER CONTRIBUTIONS (NOT DEDUCTED FROM EMPLOYEE)</div><table class=\"box3 emp\" style=\"margin-top:6pt\"><tr>")
                .append(box("UIF (Employer)", "R " + fmt(zar, p.getUifEmployer())))
                .append(box("SDL", "R " + fmt(zar, p.getSdlAmount())))
                .append(box("Total cost to company", "R " + fmt(zar, p.getTotalEarnings().add(p.getUifEmployer()).add(p.getSdlAmount()))))
                .append("</tr></table>");

        // Tax detail
        if (p.getTaxableIncome() != null) {
            String[][] items = {
                    {"Tax year", String.valueOf(p.getTaxYear())}, {"Annual taxable income", "R " + fmt(zar, p.getTaxableIncome())},
                    {"Tax before rebate", "R " + fmt(zar, p.getTaxBeforeRebate())}, {"Primary rebate", "R " + fmt(zar, p.getPrimaryRebate())}};
            b.append("<div class=\"st\" style=\"margin-top:14pt\">PAYE CALCULATION DETAIL</div><table class=\"tax\" style=\"margin-top:6pt\"><tr class=\"a\">");
            for (int i = 0; i < items.length; i++) {
                if (i == 2) b.append("</tr><tr class=\"a\">");
                b.append("<td class=\"k\">").append(esc(items[i][0])).append("</td><td class=\"v\">").append(esc(items[i][1])).append("</td>");
            }
            b.append("</tr></table>");
        }

        b.append("<div class=\"legal\">This payslip is computer generated and does not require a signature. Confidential — for the addressee only. "
                + "PAYE calculated per SARS tax tables for the applicable tax year. "
                + "UIF deducted as per the Unemployment Insurance Contributions Act.</div>");
        return HrPdfHtml.page("HandyFlow · " + run.getPayRunNumber() + " · Confidential", CSS, b.toString());
    }

    private static String box(String label, String value) {
        return "<td><div class=\"k\">" + esc(label) + "</div><div class=\"v\">" + esc(value) + "</div></td>";
    }

    /** A table of lines with their amounts. A line whose amount is zero is left out, as before. */
    private static String amountTable(List<Object[]> rows, String totalLabel, String totalValue, String kind, NumberFormat zar) {
        StringBuilder t = new StringBuilder("<table class=\"amt\" style=\"margin-top:6pt\"><thead><tr><th style=\"width:66%\">Description</th><th class=\"r\">Amount</th></tr></thead><tbody>");
        for (Object[] r : rows) {
            BigDecimal v = (BigDecimal) r[1];
            if (v == null || v.signum() == 0) continue;
            t.append("<tr><td>").append(esc((String) r[0])).append("</td><td class=\"r\">R ").append(esc(zar.format(v))).append("</td></tr>");
        }
        t.append("<tr class=\"tot ").append(kind).append("\"><td class=\"l\">").append(esc(totalLabel)).append("</td><td class=\"r\">R ").append(esc(totalValue)).append("</td></tr>");
        return t.append("</tbody></table>").toString();
    }

    private static boolean positive(BigDecimal v) { return v != null && v.signum() > 0; }

    /** "Basic salary", or what part of the period it covers when the employee joined, left or took unpaid leave. */
    private static String basicLabel(HrPayslip p) {
        if (p.getDaysInPeriod() == null || p.getDaysPaid() == null || p.getDaysInPeriod() == 0) return "Basic salary";
        boolean part = p.getDaysPaid().compareTo(BigDecimal.valueOf(p.getDaysInPeriod())) != 0;
        if (!part) return "Basic salary";
        String label = "Basic salary (" + p.getDaysPaid().stripTrailingZeros().toPlainString() + " of " + p.getDaysInPeriod() + " days";
        if (p.getUnpaidLeaveDays() != null && p.getUnpaidLeaveDays().signum() > 0)
            label += ", incl. " + p.getUnpaidLeaveDays().stripTrailingZeros().toPlainString() + " unpaid";
        return label + ")";
    }

    private static NumberFormat money() {
        NumberFormat f = NumberFormat.getInstance(new Locale("en", "ZA"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return f;
    }

    private static String fmt(NumberFormat zar, BigDecimal val) { return val == null ? "0.00" : zar.format(val); }
}
