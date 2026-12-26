package za.co.handyflow.platform.billing.invoicing;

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
        String customerName, String customerEmail, String customerVat,
        List<Line> lines,
        List<Row> totalRows, String totalText,
        List<Row> bankRows, String legalText, String totalLabel, String customerOrder) {

    /** One line as printed. A trial module is listed at no charge; a discount says which one it is. */
    public record Line(String name, String discount, String price, boolean trial) {
        public boolean hasDiscount() { return !discount.isEmpty(); }
    }

    /** HandyFlow's own details as they were hard-coded in the iText version; moved here unchanged so they can be set in one place. */
    static final String SELLER_NAME = "HandyFlow";
    static final String SELLER_VAT = "VAT Reg: 4560000001";
    private static final String SELLER_LEGAL = "HandyFlow (Pty) Ltd — Reg No. 2024/000001/07 — VAT Reg No. 4560000001. ";
    static final String SELLER_WEB = "handyflow.co.za";
    static final List<Row> BANK = List.of(
            new Row("Bank", "First National Bank"),
            new Row("Account name", "HandyFlow (Pty) Ltd"),
            new Row("Account number", "62012345678"),
            new Row("Branch code", "250655"));

    /** A line as charged. @param gross before the discount @param off the discount in rand @param source as stored, for example "VOLUME:5 modules" */
    public record Charge(String name, boolean trial, BigDecimal gross, BigDecimal pct, BigDecimal off, String source) {}

    /** A credit note has nothing to pay. */
    public boolean hasBankRows() { return !bankRows.isEmpty(); }

    public boolean hasCustomerOrder() { return customerOrder != null && !customerOrder.isBlank(); }

    /** The same document with the company's own order number on it. */
    public PlatformInvoiceModel withCustomerOrder(String order) {
        return new PlatformInvoiceModel(heading, number, periodText, issuedText, dueText, sellerName, sellerLines, customerName, customerEmail, customerVat, lines, totalRows, totalText, bankRows, legalText, totalLabel, order);
    }

    /** @param invoiceNumber the invoice it takes money off */
    public static PlatformInvoiceModel creditNote(String creditNumber, String invoiceNumber, String reason, String tenantName, String tenantEmail, String tenantVat, LocalDate issued,
                                                  BigDecimal subtotal, BigDecimal vat, BigDecimal vatPercent, BigDecimal total) {
        String pct = vatPercent == null ? "" : vatPercent.stripTrailingZeros().toPlainString();
        return new PlatformInvoiceModel("CREDIT NOTE", creditNumber, "For invoice " + invoiceNumber, "Issued: " + DocumentFormat.date(issued), "", SELLER_NAME, List.of(SELLER_VAT, SELLER_WEB),
                tenantName == null ? "" : tenantName, tenantEmail, tenantVat, List.of(new Line("Credit on invoice " + invoiceNumber + ": " + reason, "", DocumentFormat.money(subtotal), false)),
                List.of(new Row("Subtotal (excl. VAT)", DocumentFormat.money(subtotal)), new Row("VAT (" + pct + "%)", DocumentFormat.money(vat))), DocumentFormat.money(total), List.of(),
                "This credit note is issued in accordance with South African VAT Act No. 89 of 1991. " + SELLER_LEGAL, "Total credited", null);
    }

    public boolean hasCustomerVat() { return customerVat != null && !customerVat.isBlank(); }

    /** The stored source in words a customer understands. */
    static String discountText(BigDecimal pct, BigDecimal off, String source) {
        if (off == null || off.signum() == 0) return "";
        String name = source == null ? "Discount" : source.startsWith("VOLUME:") ? "Volume discount for " + source.substring(7)
                : source.startsWith("PARTNERSHIP:") ? "Partner discount, " + source.substring(12) : source.startsWith("CODE:") ? "Discount code " + source.substring(5) : "Discount";
        return name + ", " + pct.stripTrailingZeros().toPlainString() + "%: -" + DocumentFormat.money(off);
    }

    public boolean hasCustomerEmail() { return customerEmail != null && !customerEmail.isBlank(); }

    public static PlatformInvoiceModel build(String invoiceNumber, String tenantName, String tenantEmail, String tenantVat, String periodLabel,
                                             LocalDate issued, LocalDate due, List<Charge> charges,
                                             BigDecimal subtotal, BigDecimal vat, BigDecimal vatPercent, BigDecimal total) {
        List<Line> lines = new ArrayList<>();
        for (Charge c : charges) {
            BigDecimal off = c.off() == null ? BigDecimal.ZERO : c.off();
            lines.add(new Line(c.name() == null ? "" : c.name(), discountText(c.pct(), off, c.source()),
                    c.trial() ? "FREE (Trial)" : DocumentFormat.money(c.gross().subtract(off)), c.trial()));
        }
        List<Row> bank = new ArrayList<>(BANK);
        bank.add(new Row("Reference", invoiceNumber));
        String pct = vatPercent == null ? "" : vatPercent.stripTrailingZeros().toPlainString();
        return new PlatformInvoiceModel(
                "TAX INVOICE", invoiceNumber, "Period: " + periodLabel,
                "Issued: " + DocumentFormat.date(issued), "Due: " + DocumentFormat.date(due),
                SELLER_NAME, List.of(SELLER_VAT, SELLER_WEB),
                tenantName == null ? "" : tenantName, tenantEmail, tenantVat,
                List.copyOf(lines),
                List.of(new Row("Subtotal (excl. VAT)", DocumentFormat.money(subtotal)),
                        new Row("VAT (" + pct + "%)", DocumentFormat.money(vat))),
                DocumentFormat.money(total),
                List.copyOf(bank),
                "This is a tax invoice issued in accordance with South African VAT Act No. 89 of 1991. "
                        + SELLER_LEGAL + "Payment due by the date shown. Queries: billing@handyflow.co.za", "Total due", null);
    }
}
