package za.co.handyflow.platform.hr.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.HrEmp201;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import static za.co.handyflow.platform.hr.application.internal.HrPdfHtml.esc;

/**
 * The EMP201 monthly declaration as a PDF: the levies of the return, the total payable, and how to pay. The wording of the payment
 * instructions and levy descriptions is fixed text carried over unchanged from the earlier layout.
 */
@Slf4j
@Component
public class Emp201PdfGenerator {

    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMMM yyyy").withZone(SAST);
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy");

    private static final String CSS = """
            body { font-size: 9pt; }
            .band td { padding: 16pt; vertical-align: top; }
            .band .l { background: #1B3A6B; width: 70%; } .band .r { background: #0D9488; width: 30%; text-align: right; }
            .e201 { font-size: 28pt; font-weight: 700; color: #FFFFFF; } .e-sub { font-size: 11pt; color: #0D9488; } .e-sars { font-size: 9pt; color: #94A3B8; }
            .p-lbl { font-size: 9pt; font-weight: 700; color: #E1F5EE; } .p-val { font-size: 16pt; font-weight: 700; color: #FFFFFF; } .p-due { font-size: 9pt; color: #E1F5EE; }
            .badge { font-size: 9pt; font-weight: 700; text-align: center; padding: 6pt; margin: 0 0 14pt 0; }
            .badge.ok { background: #DCFCE7; color: #166534; } .badge.draft { background: #FEF3C7; color: #92400E; }
            .h { font-size: 11pt; font-weight: 700; color: #1B3A6B; margin: 10pt 0 6pt 0; padding-bottom: 2pt; border-bottom: 1.5pt solid #0D9488; page-break-after: avoid; }
            .kv td { padding: 7pt; border: 0.5pt solid #E2E8F0; font-size: 9pt; }
            .kv td.k { width: 40%; font-weight: 700; color: #64748B; } .kv.ins td.k { width: 35%; color: #0F172A; }
            .alt td { background: #F8FAFC; }
            .levy th { background: #1B3A6B; color: #FFFFFF; font-size: 9pt; padding: 8pt; }
            .levy td { padding: 8pt; border: 0.5pt solid #E2E8F0; }
            .levy tr.alt td { background: #F1F5F9; }
            .levy .t { font-size: 10pt; font-weight: 700; color: #1B3A6B; } .levy .d { font-size: 8pt; color: #64748B; } .levy .a { font-size: 10pt; font-weight: 700; text-align: right; }
            .total td { padding: 10pt; color: #FFFFFF; font-weight: 700; } .total .a { background: #0D9488; font-size: 13pt; text-align: right; } .total .t { background: #1B3A6B; font-size: 11pt; }
            .disc { font-size: 8pt; color: #64748B; background: #F8FAFC; padding: 8pt; text-align: center; margin-top: 16pt; }
            .gen { font-size: 7pt; color: #64748B; text-align: center; margin-top: 10pt; }
            """;

    public byte[] generate(HrEmp201 emp201, HrPayRun payRun,
                            String tenantName, String tenantVat,
                            int employeeCount) {
        return generate(emp201, payRun != null ? payRun.getPayRunNumber() : null, tenantName, tenantVat, employeeCount);
    }

    /** @param runLabel the pay run number, or the numbers of every run the return covers */
    public byte[] generate(HrEmp201 emp201, String runLabel,
                            String tenantName, String tenantVat,
                            int employeeCount) {
        try {
            return renderer.print(html(emp201, runLabel, tenantName, tenantVat, employeeCount, Instant.now()));
        } catch (Exception e) {
            log.error("Failed to generate EMP201 PDF: {}", e.getMessage(), e);
            throw new RuntimeException("EMP201 PDF generation failed", e);
        }
    }

    /** The finished HTML of the declaration, with every value escaped. */
    String html(HrEmp201 emp201, String runLabel, String tenantName, String tenantVat, int employeeCount, Instant now) {
        NumberFormat zar = money();
        StringBuilder b = new StringBuilder();
        String period = MONTH_FMT.format(emp201.getPeriodEnd());
        String due = DATE_FMT.format(emp201.getDueDate().atStartOfDay(SAST).toInstant());

        b.append("<table class=\"band\"><tr><td class=\"l\"><div class=\"e201\">EMP201</div><div class=\"e-sub\">Monthly Employer Declaration</div>")
                .append("<div class=\"e-sars\">South African Revenue Service</div></td><td class=\"r\"><div class=\"p-lbl\">Declaration Period</div>")
                .append("<div class=\"p-val\">").append(esc(period)).append("</div><div class=\"p-due\">Due: ").append(esc(due)).append("</div></td></tr></table>");

        String status = emp201.getStatus();
        boolean done = "SUBMITTED".equals(status) || "PAID".equals(status);
        String label = switch (status) {
            case "SUBMITTED" -> "SUBMITTED TO SARS";
            case "PAID" -> "PAYMENT CONFIRMED";
            default -> "DRAFT — NOT YET SUBMITTED";
        };
        b.append("<div class=\"badge ").append(done ? "ok" : "draft").append("\" style=\"margin-top:14pt\">").append(esc(label)).append("</div>");

        b.append("<div class=\"h\">Employer Details</div><table class=\"kv\">");
        kv(b, "Employer / Trading Name", tenantName, true);
        kv(b, "VAT Registration Number", tenantVat != null ? tenantVat : "Not registered", false);
        kv(b, "Payroll Reference Number", runLabel != null ? runLabel : "—", true);
        kv(b, "Number of Employees", String.valueOf(employeeCount), false);
        kv(b, "Period Start", DATE_FMT.format(emp201.getPeriodStart().atStartOfDay(SAST).toInstant()), true);
        kv(b, "Period End", DATE_FMT.format(emp201.getPeriodEnd().atStartOfDay(SAST).toInstant()), false);
        b.append("</table>");

        b.append("<div class=\"h\" style=\"margin-top:16pt\">Monthly Levy Breakdown</div>");
        b.append("<table class=\"levy\"><thead><tr><th style=\"width:50%\">Levy Type</th><th style=\"width:30%\">Description</th><th style=\"width:20%\">Amount (ZAR)</th></tr></thead><tbody>");
        levy(b, "PAYE", "Pay-As-You-Earn income tax withheld from employee salaries", emp201.getTotalPaye(), false, zar);
        levy(b, "UIF", "Unemployment Insurance Fund — 1% employer + 1% employee (capped at R177.12)", emp201.getTotalUif(), true, zar);
        levy(b, "SDL", "Skills Development Levy — 1% of gross payroll (if annual payroll > R500,000)", emp201.getTotalSdl(), false, zar);
        // Employment tax incentive: taken off the PAYE of the return; what exceeds the PAYE is carried forward.
        if (emp201.getTotalEti() != null && emp201.getTotalEti().signum() > 0)
            levy(b, "ETI", "Employment tax incentive claimed against PAYE" + (emp201.getEtiCarried() != null && emp201.getEtiCarried().signum() > 0
                    ? " (R " + fmt(zar, emp201.getEtiCarried()) + " more is carried forward)" : ""), emp201.getTotalEti().negate(), true, zar);
        b.append("</tbody></table>");

        b.append("<table class=\"total\" style=\"margin-top:4pt\"><tr><td class=\"t\" style=\"width:80%\">TOTAL PAYABLE TO SARS</td><td class=\"a\" style=\"width:20%\">R ")
                .append(esc(fmt(zar, emp201.getTotalPayable()))).append("</td></tr></table>");

        if (emp201.getPaymentRef() != null) {
            b.append("<div class=\"h\">Payment Reference</div><table class=\"kv\">");
            kv(b, "Payment Reference", emp201.getPaymentRef(), false);
            if (emp201.getSubmittedAt() != null) kv(b, "Submitted At", DATE_FMT.format(emp201.getSubmittedAt()), true);
            b.append("</table>");
        }

        b.append("<div class=\"h\" style=\"margin-top:16pt\">Payment Instructions</div><table class=\"kv ins\">");
        String[][] rows = {
                {"Payment Method", "eFiling (recommended), SARS branch, or EFT"},
                {"Bank", "ABSA Bank"},
                {"Account Number", "4048685083"},
                {"Branch Code", "632005"},
                {"Account Name", "South African Revenue Service"},
                {"Payment Ref", "Use your PAYE reference number as the payment reference"},
                {"Due Date", due + " (7th of the following month)"},
        };
        for (int i = 0; i < rows.length; i++) kv(b, rows[i][0], rows[i][1], i % 2 == 0);
        b.append("</table>");

        b.append("<div class=\"disc\">This EMP201 declaration was generated by HandyFlow. "
                + "Employers must submit this declaration via SARS eFiling or at a SARS branch. "
                + "Late submissions attract penalties and interest. "
                + "Ensure your PAYE reference number appears on all payments.</div>");
        b.append("<div class=\"gen\">Generated by HandyFlow · ").append(esc(DATE_FMT.format(now))).append(" · For official submission use SARS eFiling</div>");
        return HrPdfHtml.page("EMP201 · " + period, CSS, b.toString());
    }

    private static void kv(StringBuilder b, String label, String value, boolean alt) {
        b.append(alt ? "<tr class=\"alt\">" : "<tr>").append("<td class=\"k\">").append(esc(label)).append("</td><td>").append(esc(value)).append("</td></tr>");
    }

    private static void levy(StringBuilder b, String type, String description, BigDecimal amount, boolean alt, NumberFormat zar) {
        b.append(alt ? "<tr class=\"alt\">" : "<tr>").append("<td class=\"t\">").append(esc(type)).append("</td><td class=\"d\">").append(esc(description))
                .append("</td><td class=\"a\">R ").append(esc(fmt(zar, amount))).append("</td></tr>");
    }

    private static NumberFormat money() {
        NumberFormat f = NumberFormat.getInstance(new Locale("en", "ZA"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return f;
    }

    private static String fmt(NumberFormat zar, BigDecimal val) { return val == null ? "0.00" : zar.format(val); }
}
