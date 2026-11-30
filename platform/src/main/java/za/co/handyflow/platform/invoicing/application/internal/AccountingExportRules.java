package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Issued invoices as a CSV an accounting package can import (chunk 94): one row per invoice line, amounts in rand before VAT.
 * Pure rules; the column layouts of the packages live here and nowhere else, so a change to a package's import template is a change to one method.
 */
public final class AccountingExportRules {

    public static final int MAX_LINES = 50_000;
    public static final int MAX_DAYS = 366;
    public static final List<String> FORMATS = List.of("xero", "sage", "generic");

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;

    private AccountingExportRules() {}

    /** One invoice line with its invoice's header facts. */
    public record Row(String invoiceNumber, String customerName, String email, String reference, LocalDate issued, LocalDate due,
                      String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPercent, BigDecimal vatRate) {}

    /** How the lines are coded in the package: the sales account, and the names the package gives its 15% and zero-rated VAT. */
    public record Options(String salesAccount, String taxStandard, String taxZero) {
        public static Options defaults() { return new Options("200", "15% (VAT on Income)", "Zero Rated"); }
        public Options withDefaults() {
            Options d = defaults();
            return new Options(blank(salesAccount) ? d.salesAccount : salesAccount.trim(), blank(taxStandard) ? d.taxStandard : taxStandard.trim(), blank(taxZero) ? d.taxZero : taxZero.trim());
        }
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    public static String clean(String format) { return format == null ? "" : format.trim().toLowerCase(Locale.ROOT); }

    /** Null when the request can be served. */
    public static String problem(String format, LocalDate from, LocalDate to) {
        if (!FORMATS.contains(clean(format))) return "Choose a format: " + String.join(", ", FORMATS) + ".";
        if (from == null || to == null) return "Give the first and last date to export.";
        if (to.isBefore(from)) return "The last date is before the first.";
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) return "Export at most one year at a time.";
        return null;
    }

    public static String csv(String format, List<Row> rows, Options options) {
        Options o = (options == null ? Options.defaults() : options).withDefaults();
        return switch (clean(format)) {
            case "xero" -> xero(rows, o);
            case "sage" -> sage(rows, o);
            default -> generic(rows);
        };
    }

    public static String fileName(String format, LocalDate from, LocalDate to) {
        return "invoices-" + clean(format) + "-" + from + "-to-" + to + ".csv";
    }

    static String xero(List<Row> rows, Options o) {
        StringBuilder sb = new StringBuilder();
        line(sb, "*ContactName", "EmailAddress", "POAddressLine1", "POAddressLine2", "POAddressLine3", "POAddressLine4", "POCity", "PORegion", "POPostalCode", "POCountry",
                "*InvoiceNumber", "Reference", "*InvoiceDate", "*DueDate", "InventoryItemCode", "*Description", "*Quantity", "*UnitAmount", "Discount", "*AccountCode", "*TaxType",
                "TrackingName1", "TrackingOption1", "TrackingName2", "TrackingOption2", "Currency", "BrandingTheme");
        for (Row r : rows) {
            line(sb, r.customerName(), r.email(), "", "", "", "", "", "", "", "",
                    r.invoiceNumber(), r.reference(), date(r.issued(), DMY), date(r.due() != null ? r.due() : r.issued(), DMY), "", r.description(), num(r.quantity()), num(r.unitPrice()),
                    r.discountPercent() != null && r.discountPercent().signum() > 0 ? num(r.discountPercent()) : "", o.salesAccount(), tax(r, o),
                    "", "", "", "", "", "");
        }
        return sb.toString();
    }

    static String sage(List<Row> rows, Options o) {
        StringBuilder sb = new StringBuilder();
        line(sb, "Customer", "Email", "Invoice Number", "Date", "Due Date", "Reference", "Description", "Quantity", "Unit Price", "Discount %", "Ledger Account", "Tax Rate");
        for (Row r : rows) {
            line(sb, r.customerName(), r.email(), r.invoiceNumber(), date(r.issued(), DMY), date(r.due() != null ? r.due() : r.issued(), DMY), r.reference(), r.description(),
                    num(r.quantity()), num(r.unitPrice()), r.discountPercent() != null && r.discountPercent().signum() > 0 ? num(r.discountPercent()) : "", o.salesAccount(), tax(r, o));
        }
        return sb.toString();
    }

    static String generic(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        line(sb, "invoice_number", "customer", "email", "reference", "issued", "due", "description", "quantity", "unit_price", "discount_percent", "vat_rate", "line_total_excl_vat");
        for (Row r : rows) {
            BigDecimal d = r.discountPercent() == null ? BigDecimal.ZERO : r.discountPercent();
            BigDecimal total = DiscountRules.lineTotal(r.quantity(), r.unitPrice(), d);
            line(sb, r.invoiceNumber(), r.customerName(), r.email(), r.reference(), date(r.issued(), ISO), date(r.due(), ISO), r.description(),
                    num(r.quantity()), num(r.unitPrice()), num(d), num(r.vatRate()), num(total));
        }
        return sb.toString();
    }

    private static String tax(Row r, Options o) {
        return r.vatRate() != null && r.vatRate().signum() > 0 ? o.taxStandard() : o.taxZero();
    }

    private static String date(LocalDate d, DateTimeFormatter f) { return d == null ? "" : d.format(f); }

    private static String num(BigDecimal n) { return n == null ? "" : n.stripTrailingZeros().scale() < 0 ? n.setScale(0).toPlainString() : n.stripTrailingZeros().toPlainString(); }

    private static void line(StringBuilder sb, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(cell(cells[i]));
        }
        sb.append("\r\n");
    }

    /**
     * One CSV cell. Text that a spreadsheet would run as a formula (starting with = + - @ or a tab or return) gets a leading apostrophe,
     * so a customer called "=HYPERLINK(...)" cannot do anything when the file is opened.
     */
    public static String cell(String v) {
        if (v == null || v.isEmpty()) return "";
        String s = v;
        char c = s.charAt(0);
        if (c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') s = "'" + s;
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0)
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
