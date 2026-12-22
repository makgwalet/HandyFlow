package za.co.handyflow.platform.hr.application.internal;

import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Employer;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Tone;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static za.co.handyflow.platform.hr.application.internal.HrDocumentKit.*;

/**
 * The EMP201 summary as HTML: the month's PAYE, SDL and UIF from payroll, the employment tax incentive taken off, the amount
 * payable, the due date and where the return stands.
 * <p>
 * It is the employer's working paper, not the SARS return. The return is made on eFiling (or e@syFile) and paid with the payment
 * reference number (PRN) SARS gives for it, so no bank account is printed here: SARS's banking details must come from SARS.
 */
public final class Emp201Document {

    private Emp201Document() {}

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    /**
     * @param status       DRAFT, SUBMITTED or PAID
     * @param runs         the pay runs the return covers, e.g. "PR-2026-11-001, PR-2026-11-002"
     * @param paymentRef   the PRN or payment reference recorded when the return was submitted; may be null
     * @param preparedOn   the date this summary was printed
     */
    public record Print(LocalDate periodStart, LocalDate periodEnd, LocalDate dueDate, String status, boolean overdue,
                        String runs, int employees,
                        BigDecimal paye, BigDecimal sdl, BigDecimal uif, BigDecimal eti, BigDecimal etiCarried, BigDecimal payable,
                        String paymentRef, LocalDate submittedOn, LocalDate paidOn, BigDecimal paidAmount, LocalDate preparedOn) {}

    public static String html(Print e, DocumentBranding brand, Employer employer) {
        StringBuilder b = new StringBuilder(9_000);
        String month = e.periodEnd() == null ? "" : e.periodEnd().format(MONTH);

        b.append(header(brand, employer, "EMP201 · Monthly employer declaration", month, List.of(
                "Due to SARS by " + DocumentFormat.date(e.dueDate()),
                "Prepared " + DocumentFormat.date(e.preparedOn()))));

        b.append(metaStrip(List.of(
                new String[]{"PAYE reference", or(employer.payeReference(), "Not set")},
                new String[]{"SDL reference", or(employer.sdlReference(), "Not set")},
                new String[]{"UIF reference", or(employer.uifReference(), "Not set")},
                new String[]{"Employees paid", String.valueOf(e.employees())},
                new String[]{"Tax period", DocumentFormat.shortDate(e.periodStart()) + " – " + DocumentFormat.shortDate(e.periodEnd())})));

        b.append("<div style=\"margin-top:7pt\">").append(statusPill(e));
        if (e.overdue()) b.append(" ").append(pill("Overdue", Tone.RED));
        b.append("</div>");

        // The declaration lines.
        b.append("<table class=\"data section\"><thead><tr><th style=\"width:22%\">Tax</th><th>What it is</th><th class=\"num\" style=\"width:22%\">Amount</th></tr></thead><tbody>");
        row(b, "PAYE", "Employees' tax withheld from pay this month", DocumentFormat.money(e.paye()));
        row(b, "SDL", "Skills development levy on remuneration. Employers whose yearly payroll is under the SDL threshold for the tax year do not pay it", DocumentFormat.money(e.sdl()));
        row(b, "UIF", "Unemployment insurance, 1% from employees and 1% from the employer, up to the monthly ceiling", DocumentFormat.money(e.uif()));
        if (positive(e.eti()))
            row(b, "ETI", "Employment tax incentive claimed, taken off PAYE", "− " + DocumentFormat.money(e.eti()));
        b.append("</tbody></table>");

        b.append("<table class=\"band accent-bg avoid\"><tr><td><div class=\"band-label\">Payable to SARS</div><div class=\"band-sub\">By ")
                .append(esc(DocumentFormat.date(e.dueDate()))).append("</div></td><td class=\"band-amt\">")
                .append(esc(DocumentFormat.money(e.payable()))).append("</td></tr></table>");

        // Where the return stands, and how to file it.
        List<String[]> standing = new ArrayList<>();
        standing.add(new String[]{"Status", statusText(e.status())});
        standing.add(new String[]{"Submitted", e.submittedOn() == null ? "Not yet" : DocumentFormat.date(e.submittedOn())});
        standing.add(new String[]{"Payment reference", or(e.paymentRef(), "Not recorded")});
        standing.add(new String[]{"Paid", e.paidOn() == null ? "Not yet" : DocumentFormat.date(e.paidOn())
                + (e.paidAmount() == null ? "" : "  ·  " + DocumentFormat.money(e.paidAmount()))});
        if (e.paidAmount() != null && e.payable() != null && e.paidAmount().compareTo(e.payable()) != 0)
            standing.add(new String[]{"Difference", DocumentFormat.money(e.payable().subtract(e.paidAmount()))});
        String how = "<p class=\"small\" style=\"margin-bottom:4pt\">Capture these figures on the EMP201 for " + esc(month)
                + " on SARS eFiling (or e@syFile) and submit it by the due date.</p>"
                + "<p class=\"small\" style=\"margin-bottom:4pt\">Pay with the <b>payment reference number (PRN)</b> that eFiling shows for this return, "
                + "through eFiling or your bank's SARS payment option. Do not use the PAYE reference as the payment reference.</p>"
                + "<p class=\"small muted\">Late payment attracts a penalty and interest.</p>";
        b.append(panelRow(List.of(new Panel("Return", keyValues(standing)), new Panel("How to file and pay", how))));

        if (positive(e.etiCarried()))
            b.append("<div class=\"notice\"><p>").append(esc("Employment tax incentive of " + DocumentFormat.money(e.etiCarried())
                    + " is more than this month's PAYE allows, so it is carried forward to a later return.")).append("</p></div>");
        if (e.overdue())
            b.append("<div class=\"notice red\"><p>").append(esc("This return was due on " + DocumentFormat.date(e.dueDate())
                    + " and is not marked as paid.")).append("</p></div>");

        b.append(panelRow(List.of(new Panel("Pay runs in this return", "<div>" + esc(or(e.runs(), "None")) + "</div>"))));

        b.append(fineprint(List.of(
                "This is a summary from " + or(employer.name(), "the employer") + "'s payroll to help complete the EMP201. It is not the SARS return "
                        + "and is not proof of submission or payment.",
                "Amounts come from the finalised payslips of the pay runs listed. Check them against the payroll reports before you submit.")));

        String footer = or(employer.name(), "") + "  ·  EMP201 " + month + (present(employer.payeReference()) ? "  ·  PAYE " + employer.payeReference() : "");
        return page("EMP201 " + month, brand, footer, null, b.toString());
    }

    private static void row(StringBuilder b, String tax, String what, String amount) {
        b.append("<tr><td class=\"code\">").append(esc(tax)).append("</td><td class=\"muted\">").append(esc(what))
                .append("</td><td class=\"num strong\">").append(esc(amount)).append("</td></tr>");
    }

    private static String statusPill(Print e) {
        return switch (e.status() == null ? "" : e.status()) {
            case "PAID" -> pill("Paid", Tone.GREEN);
            case "SUBMITTED" -> pill("Submitted · payment outstanding", Tone.AMBER);
            default -> pill("Not yet submitted", Tone.GREY);
        };
    }

    static String statusText(String status) {
        return switch (status == null ? "" : status) {
            case "PAID" -> "Submitted and paid";
            case "SUBMITTED" -> "Submitted, payment outstanding";
            default -> "Not yet submitted";
        };
    }

    private static boolean positive(BigDecimal v) { return v != null && v.signum() > 0; }
}
