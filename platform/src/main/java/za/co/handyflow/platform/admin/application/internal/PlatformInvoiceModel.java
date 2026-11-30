package za.co.handyflow.platform.admin.application.internal;

import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything the platform's own subscription invoice (HandyFlow billing a company for its modules) prints. Pure: the service gathers the
 * numbers, this decides the wording. Layout is {@code resources/documents/platform-invoice.html}.
 */
public record PlatformInvoiceModel(
        String heading, String number, String periodText, String issuedText, String dueText,
        String sellerName, List<String> sellerLines,
        String customerName, String customerEmail,
        List<Line> lines,
        List<Row> totalRows, String totalText,
        List<Row> bankRows, String legalText) {

    /** One module on the invoice; a trial module is listed at no charge. */
    public record Line(String name, String status, String price, boolean trial) {}

    /** HandyFlow's own details as they were hard-coded in the iText version; moved here unchanged so they can be set in one place. */
    static final String SELLER_NAME = "HandyFlow";
    static final String SELLER_VAT = "VAT Reg: 4560000001";
    static final String SELLER_WEB = "handyflow.co.za";
    static final List<Row> BANK = List.of(
            new Row("Bank", "First National Bank"),
            new Row("Account name", "HandyFlow (Pty) Ltd"),
            new Row("Account number", "62012345678"),
            new Row("Branch code", "250655"));

    /** A module as billed: its name, whether it is a trial, and what it costs this month. */
    public record Module(String name, boolean active, BigDecimal price) {}

    public boolean hasCustomerEmail() { return customerEmail != null && !customerEmail.isBlank(); }

    public static PlatformInvoiceModel build(String invoiceNumber, String tenantName, String tenantEmail, String periodLabel,
                                             LocalDate issued, LocalDate due, List<Module> modules,
                                             BigDecimal subtotal, BigDecimal vat, BigDecimal vatPercent, BigDecimal total) {
        List<Line> lines = new ArrayList<>();
        for (Module m : modules) {
            boolean active = m.active();
            lines.add(new Line(m.name() == null ? "" : m.name(), active ? "Active" : "Trial",
                    active ? DocumentFormat.money(m.price()) : "FREE (Trial)", !active));
        }
        List<Row> bank = new ArrayList<>(BANK);
        bank.add(new Row("Reference", invoiceNumber));
        String pct = vatPercent == null ? "" : vatPercent.stripTrailingZeros().toPlainString();
        return new PlatformInvoiceModel(
                "TAX INVOICE", invoiceNumber, "Period: " + periodLabel,
                "Issued: " + DocumentFormat.date(issued), "Due: " + DocumentFormat.date(due),
                SELLER_NAME, List.of(SELLER_VAT, SELLER_WEB),
                tenantName == null ? "" : tenantName, tenantEmail,
                List.copyOf(lines),
                List.of(new Row("Subtotal (excl. VAT)", DocumentFormat.money(subtotal)),
                        new Row("VAT (" + pct + "%)", DocumentFormat.money(vat))),
                DocumentFormat.money(total),
                List.copyOf(bank),
                "This is a tax invoice issued in accordance with South African VAT Act No. 89 of 1991. "
                        + "HandyFlow (Pty) Ltd — Reg No. 2024/000001/07 — VAT Reg No. 4560000001. "
                        + "Payment due within 30 days of invoice date. Queries: billing@handyflow.co.za");
    }
}
