package za.co.handyflow.platform.hr.application.internal;

import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Employer;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Item;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Panel;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Tone;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static za.co.handyflow.platform.hr.application.internal.HrDocumentKit.*;

/**
 * The payslip as HTML. Pure: everything arrives already formatted in {@link Print}, so the layout can be checked without a
 * database. {@link PayslipPdfGenerator} maps the entities into a {@code Print}.
 * <p>
 * Contents follow BCEA section 33(1): employer name and address; employee name and occupation; the period; remuneration in money;
 * each deduction with its amount and purpose; the actual amount paid; and, where relevant, the details of other payments. South
 * African payslips also usually show the PAYE and UIF references, year-to-date figures and leave balances, so they are here too.
 */
public final class PayslipDocument {

    private PayslipDocument() {}

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    /**
     * @param status      the pay run's status; anything but FINALISED or COMPLETED prints a DRAFT watermark
     * @param earnings    non-zero earnings only, basic salary first
     * @param deductions  non-zero deductions only
     * @param employer    what the employer pays on top (UIF employer share, SDL, fund contributions)
     * @param benefits    taxable benefits not paid in cash
     * @param leave       leave available, or empty to leave the panel out
     * @param leaveAsAt   the date the leave balances were read
     * @param notes       short sentences that explain the period (part month, final pay, severance directive)
     */
    public record Print(String runNumber, LocalDate periodStart, LocalDate periodEnd, LocalDate payDate, String status, Integer taxYear,
                        String employeeName, String employeeNumber, String jobTitle, String department, String idMasked,
                        String taxNumberMasked, String payFrequency, LocalDate startDate, LocalDate endDate, String bankLine,
                        boolean finalPay,
                        List<Item> earnings, String totalEarnings,
                        List<Item> deductions, String totalDeductions,
                        String netPay,
                        List<Item> employer, String costToCompany,
                        List<Item> benefits,
                        List<Item> ytd,
                        List<Item> tax,
                        List<Item> leave, LocalDate leaveAsAt,
                        List<String> notes) {
        public Print {
            earnings = earnings == null ? List.of() : List.copyOf(earnings);
            deductions = deductions == null ? List.of() : List.copyOf(deductions);
            employer = employer == null ? List.of() : List.copyOf(employer);
            benefits = benefits == null ? List.of() : List.copyOf(benefits);
            ytd = ytd == null ? List.of() : List.copyOf(ytd);
            tax = tax == null ? List.of() : List.copyOf(tax);
            leave = leave == null ? List.of() : List.copyOf(leave);
            notes = notes == null ? List.of() : List.copyOf(notes);
        }

        public boolean issued() { return "FINALISED".equals(status) || "COMPLETED".equals(status); }
    }

    /** "November 2026" for a whole calendar month, otherwise "1 Nov 2026 – 15 Nov 2026". */
    static String periodTitle(LocalDate start, LocalDate end) {
        if (start == null || end == null) return "Payslip";
        boolean wholeMonth = start.getDayOfMonth() == 1 && end.equals(start.withDayOfMonth(start.lengthOfMonth()));
        return wholeMonth ? end.format(MONTH) : DocumentFormat.shortDate(start) + " – " + DocumentFormat.shortDate(end);
    }

    public static String html(Print p, DocumentBranding brand, Employer employer) {
        StringBuilder b = new StringBuilder(14_000);
        String period = periodTitle(p.periodStart(), p.periodEnd());

        b.append(header(brand, employer, "Payslip", period, List.of(
                "Pay date " + DocumentFormat.date(p.payDate()),
                "Reference " + or(p.runNumber(), "—") + (p.taxYear() == null ? "" : "  ·  Tax year " + taxYearLabel(p.taxYear())))));

        // Who and when.
        b.append(metaStrip(List.of(
                new String[]{"Employee", p.employeeName()},
                new String[]{"Employee no.", p.employeeNumber()},
                new String[]{"Pay period", DocumentFormat.shortDate(p.periodStart()) + " – " + DocumentFormat.shortDate(p.periodEnd())},
                new String[]{"Pay date", DocumentFormat.shortDate(p.payDate())})));

        if (!p.issued() || p.finalPay()) {
            b.append("<div style=\"margin-top:7pt\">");
            if (!p.issued()) b.append(pill("Draft · not yet approved", Tone.AMBER)).append(" ");
            if (p.finalPay()) b.append(pill("Final pay" + (p.endDate() == null ? "" : " · last day " + DocumentFormat.shortDate(p.endDate())), Tone.GREY));
            b.append("</div>");
        }

        // Employee and payment details in one panel. The pay date and reference are already in the header.
        b.append(panelRow(List.of(new Panel("Employee", twoKeyValues(
                List.of(new String[]{"Occupation", p.jobTitle()},
                        new String[]{"Department", p.department()},
                        new String[]{"ID number", p.idMasked()},
                        new String[]{"Tax number", p.taxNumberMasked()}),
                List.of(new String[]{"Employed since", DocumentFormat.date(p.startDate())},
                        new String[]{"Pay frequency", p.payFrequency()},
                        new String[]{"Paid into", or(p.bankLine(), "No bank account on record")}))))));

        // Earnings and deductions.
        b.append("<table class=\"cols section\"><tr><td class=\"col col-l\">");
        b.append(itemTable("Earnings", "Amount", p.earnings(), "Total earnings", p.totalEarnings()));
        b.append("</td><td class=\"col col-r\">");
        b.append(itemTable("Deductions", "Amount", p.deductions(), "Total deductions", p.totalDeductions()));
        b.append("</td></tr></table>");

        // Net pay.
        b.append("<table class=\"band accent-bg avoid\"><tr><td><div class=\"band-label\">Net pay</div><div class=\"band-sub\">")
                .append(esc(present(p.bankLine()) ? "Paid into " + p.bankLine() + " on " + DocumentFormat.date(p.payDate())
                        : "Payable on " + DocumentFormat.date(p.payDate())))
                .append("</div></td><td class=\"band-amt\">").append(esc(p.netPay())).append("</td></tr></table>");

        // Year to date, employer contributions and, when given, leave.
        List<Panel> small = new ArrayList<>();
        small.add(new Panel("Year to date" + (p.taxYear() == null ? "" : " · " + taxYearLabel(p.taxYear())), mini(p.ytd(), false)));
        List<Item> employerRows = new ArrayList<>(p.employer());
        if (present(p.costToCompany())) employerRows.add(new Item("Cost to company", p.costToCompany()));
        small.add(new Panel("Paid by the employer", mini(employerRows, present(p.costToCompany()))));
        if (!p.leave().isEmpty())
            small.add(new Panel("Leave available" + (p.leaveAsAt() == null ? "" : " · " + DocumentFormat.shortDate(p.leaveAsAt())), mini(p.leave(), false)));
        b.append(panelRow(small));

        // Taxable benefits and how PAYE was worked out.
        if (!p.benefits().isEmpty() || !p.tax().isEmpty()) {
            b.append("<table class=\"cols section avoid\"><tr><td class=\"col col-l\">");
            if (!p.benefits().isEmpty())
                b.append(itemTable("Taxable benefits (not paid in cash)", "Value", p.benefits(), null, null));
            b.append("</td><td class=\"col col-r\">");
            if (!p.tax().isEmpty()) b.append(itemTable("How PAYE was worked out", "Amount", p.tax(), null, null));
            b.append("</td></tr></table>");
        }

        if (!p.notes().isEmpty()) {
            b.append("<div class=\"notice\">");
            for (String n : p.notes()) b.append("<p>").append(esc(n)).append("</p>");
            b.append("</div>");
        }

        b.append(fineprint(List.of(
                "Private and confidential. This payslip is issued under section 33 of the Basic Conditions of Employment Act and was produced by "
                        + or(employer.name(), "the employer") + "'s payroll; it needs no signature.",
                "PAYE is worked out on the SARS tables for the tax year of the pay date. UIF is 1% from the employee and 1% from the employer, "
                        + "up to the monthly ceiling. Query anything on this payslip with your employer's HR or payroll office.")));

        String footer = or(employer.name(), "") + "  ·  Payslip " + or(p.runNumber(), "") + "  ·  " + or(p.employeeName(), "") + "  ·  Confidential";
        return page("Payslip " + or(p.employeeNumber(), "") + " " + period, brand, footer, p.issued() ? null : "DRAFT", b.toString());
    }

    /** SARS names a tax year by the year it ends: 2027 is "2026/27". */
    static String taxYearLabel(int taxYear) {
        return (taxYear - 1) + "/" + String.format("%02d", taxYear % 100);
    }
}
