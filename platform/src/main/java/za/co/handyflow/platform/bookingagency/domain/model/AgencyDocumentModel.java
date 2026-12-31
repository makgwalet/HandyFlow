package za.co.handyflow.platform.bookingagency.domain.model;

import za.co.handyflow.platform.shared.InvoiceVat;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The words and sums on the agency's invoice and statement PDFs. Pure: it takes plain values and returns text, so it can be
 * tested without Spring or a PDF engine. The layout is in resources/documents/booking-agency-*.html.
 *
 * "Tax invoice" is printed only when the agency has given a VAT number and the invoice carries VAT. Otherwise it says "Invoice",
 * because calling a document a tax invoice without a VAT number is wrong.
 */
public final class AgencyDocumentModel {

    private AgencyDocumentModel() {}

    public record Party(String name, List<String> lines, String taxLine) {
        public boolean hasTaxLine() { return taxLine != null && !taxLine.isBlank(); }
    }
    public record Row(String label, String value) {}
    public record Line(String description, String sub, String qty, String unit, String unitPrice, String vat, String amount) {
        public boolean hasSub() { return sub != null && !sub.isBlank(); }
    }

    /** What the supplier (the agency) and customer (its client) look like on paper. */
    public record Parties(Party supplier, Party customer) {}

    public record InvoiceDoc(String heading, String number, String dateText, String dueText, String dueAmount, String dueLabel,
                             Party supplier, Party customer, String title, boolean showVat, List<Line> lines,
                             List<Row> totalRows, String totalLabel, String totalText, List<Row> adjustmentRows,
                             List<Row> bankRows, String notes, String terms, String footerLine) {
        public boolean hasTitle() { return title != null && !title.isBlank(); }
        public boolean hasBank() { return !bankRows.isEmpty(); }
        public boolean hasNotes() { return notes != null && !notes.isBlank(); }
        public boolean hasTerms() { return terms != null && !terms.isBlank(); }
        public boolean hasCustomerReference() { return false; }
        public String customerReference() { return ""; }
    }

    /** All the agency's own details, with blanks already turned into null. */
    public record Supplier(String name, String registrationNumber, String email, String phone, String address, String vatNumber,
                           String bankName, String bankAccountHolder, String bankAccountNumber, String bankBranchCode, String terms) {}

    public record Customer(String name, String contactName, String email, String phone) {}

    public record InvoiceFacts(String number, String description, LocalDate invoiceDate, LocalDate dueDate, LocalDate periodStart, LocalDate periodEnd,
                               BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total, BigDecimal amountPaid, String status, String voidReason,
                               List<LineFact> lines, BigDecimal credited) {
        public InvoiceFacts(String number, String description, LocalDate invoiceDate, LocalDate dueDate, LocalDate periodStart, LocalDate periodEnd,
                            BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total, BigDecimal amountPaid, String status, String voidReason) {
            this(number, description, invoiceDate, dueDate, periodStart, periodEnd, subtotal, vatAmount, total, amountPaid, status, voidReason, null, null);
        }
        public InvoiceFacts(String number, String description, LocalDate invoiceDate, LocalDate dueDate, LocalDate periodStart, LocalDate periodEnd,
                            BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total, BigDecimal amountPaid, String status, String voidReason, List<LineFact> lines) {
            this(number, description, invoiceDate, dueDate, periodStart, periodEnd, subtotal, vatAmount, total, amountPaid, status, voidReason, lines, null);
        }
    }

    /** One invoice line as stored. */
    public record LineFact(String description, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount, String vatType, BigDecimal vatRate) {
        public LineFact(String description, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount) { this(description, unit, quantity, unitPrice, amount, null, null); }

        /** The VAT column: "15%", "0%" or "exempt"; {@code whole} on an invoice whose VAT was worked out as one amount. */
        String vat(String whole) { return vatType == null ? whole : "EXEMPT".equals(vatType) ? "exempt" : DocumentFormat.percent(vatRate); }
    }

    static String quantityText(BigDecimal q) {
        if (q == null) return "1";
        BigDecimal t = q.stripTrailingZeros();
        return t.scale() < 0 ? t.setScale(0).toPlainString() : t.toPlainString();
    }

    public static InvoiceDoc invoice(InvoiceFacts f, Supplier s, Customer c) {
        // An invoice of a registered company shows its VAT also when that is nil.
        String type = f.lines() == null ? null : f.lines().stream().map(LineFact::vatType).filter(java.util.Objects::nonNull).distinct().reduce((a, b) -> InvoiceVat.MIXED).orElse(null);
        boolean hasVat = type == null ? f.vatAmount() != null && f.vatAmount().signum() > 0 : !"NOT_REGISTERED".equals(type);
        boolean taxInvoice = (type == null ? hasVat : InvoiceVat.taxInvoice(type)) && has(s.vatNumber());
        String heading = taxInvoice ? "TAX INVOICE" : "INVOICE";
        BigDecimal paid = nz(f.amountPaid());
        boolean voided = InvoiceRules.VOID.equals(f.status());
        BigDecimal credited = nz(f.credited());
        BigDecimal balance = voided ? BigDecimal.ZERO : nz(f.total()).subtract(paid).subtract(credited).max(BigDecimal.ZERO);

        String vatRate = type != null ? DocumentFormat.percent(f.lines().stream().map(LineFact::vatRate).max(BigDecimal::compareTo).orElseThrow())
                : hasVat && nz(f.subtotal()).signum() > 0 ? DocumentFormat.percent(f.vatAmount().multiply(BigDecimal.valueOf(100)).divide(f.subtotal(), 0, RoundingMode.HALF_UP))
                : "0%";
        String desc = has(f.description()) ? f.description() : "Monthly retainer";
        String sub = f.periodStart() != null && f.periodEnd() != null
                ? DocumentFormat.date(f.periodStart()) + " to " + DocumentFormat.date(f.periodEnd()) : null;
        List<Line> lines = new ArrayList<>();
        if (f.lines() == null || f.lines().isEmpty()) {
            lines.add(new Line(desc, sub, "1", "month", DocumentFormat.number(f.subtotal(), 2), vatRate, DocumentFormat.number(f.subtotal(), 2)));
        } else {
            boolean first = true;
            for (LineFact l : f.lines()) {
                lines.add(new Line(l.description(), first ? sub : null, quantityText(l.quantity()), l.unit(), DocumentFormat.number(l.unitPrice(), 2), l.vat(vatRate),
                        DocumentFormat.number(l.amount(), 2)));
                first = false;
            }
        }

        List<Row> totals = new ArrayList<>();
        totals.add(new Row("Subtotal", DocumentFormat.money(f.subtotal())));
        if (hasVat) totals.add(new Row(type != null && f.vatAmount().signum() == 0 ? InvoiceVat.label(type, BigDecimal.ZERO) : "VAT " + vatRate, DocumentFormat.money(f.vatAmount())));
        List<Row> adjust = new ArrayList<>();
        if (credited.signum() > 0) adjust.add(new Row("Credited", DocumentFormat.money(credited.negate())));
        if (paid.signum() > 0) adjust.add(new Row("Paid", DocumentFormat.money(paid.negate())));

        List<Row> bank = new ArrayList<>();
        addIf(bank, "Bank", s.bankName());
        addIf(bank, "Account holder", s.bankAccountHolder());
        addIf(bank, "Account number", s.bankAccountNumber());
        addIf(bank, "Branch code", s.bankBranchCode());
        if (!bank.isEmpty()) bank.add(new Row("Reference", f.number()));

        String notes = voided ? "This invoice has been cancelled." + (has(f.voidReason()) ? " Reason: " + f.voidReason() : "") : null;
        return new InvoiceDoc(heading, f.number(), DocumentFormat.date(f.invoiceDate()), DocumentFormat.date(f.dueDate()),
                DocumentFormat.money(balance), voided ? "Amount due (cancelled)" : "Amount due",
                supplier(s), customer(c), null, hasVat, lines, totals, "Total", DocumentFormat.money(f.total()), adjust, bank,
                notes, s.terms(), footer(s));
    }

    public record CreditFacts(String number, LocalDate issueDate, String invoiceNumber, LocalDate invoiceDate, String reason,
                              BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total) {}

    /** A credit note, laid out like an invoice but saying what it credits and why. Reuses the InvoiceDoc shape. */
    public static InvoiceDoc creditNote(CreditFacts f, Supplier s, Customer c) {
        boolean hasVat = f.vatAmount() != null && f.vatAmount().signum() > 0;
        boolean tax = hasVat && has(s.vatNumber());
        String heading = tax ? "TAX CREDIT NOTE" : "CREDIT NOTE";
        String vatRate = hasVat && nz(f.subtotal()).signum() > 0
                ? DocumentFormat.percent(f.vatAmount().multiply(BigDecimal.valueOf(100)).divide(f.subtotal(), 0, RoundingMode.HALF_UP)) : "0%";
        String shown = DocumentFormat.number(f.subtotal(), 2);
        List<Line> lines = List.of(new Line("Credit against invoice " + f.invoiceNumber(), "Issued " + DocumentFormat.date(f.invoiceDate()), "1", "credit", shown, vatRate, shown));
        List<Row> totals = new ArrayList<>();
        totals.add(new Row("Subtotal", DocumentFormat.money(f.subtotal())));
        if (hasVat) totals.add(new Row("VAT " + vatRate, DocumentFormat.money(f.vatAmount())));
        String notes = "Reason: " + f.reason().trim() + ". This credit reduces what is owed on invoice " + f.invoiceNumber() + ".";
        return new InvoiceDoc(heading, f.number(), DocumentFormat.date(f.issueDate()), f.invoiceNumber(),
                DocumentFormat.money(f.total()), "Total credited",
                supplier(s), customer(c), null, hasVat, lines, totals, "Total credit", DocumentFormat.money(f.total()), List.of(), List.of(),
                notes, null, footer(s));
    }

    public record StatementEntry(String number, String issued, String due, String total, String paid, String balance, boolean warn) {}
    public record Bucket(String label, String amount, boolean warn) {}
    public record StatementDoc(String heading, String generatedText, Party supplier, Party customer, String totalOutstanding,
                               List<Bucket> buckets, List<StatementEntry> entries, List<Row> bankRows, String terms, String footerLine) {
        public boolean hasEntries() { return !entries.isEmpty(); }
        public boolean hasBank() { return !bankRows.isEmpty(); }
        public boolean hasTerms() { return terms != null && !terms.isBlank(); }
    }

    public record OpenInvoice(String number, LocalDate invoiceDate, LocalDate dueDate, BigDecimal total, BigDecimal paid, BigDecimal balance, long daysOverdue) {}

    public static StatementDoc statement(LocalDate asOf, List<OpenInvoice> open, Map<String, BigDecimal> buckets, BigDecimal totalOutstanding, Supplier s, Customer c) {
        String[][] names = {{"CURRENT", "Not yet due"}, {"D1_30", "1 to 30 days"}, {"D31_60", "31 to 60 days"}, {"D61_90", "61 to 90 days"}, {"D90_PLUS", "Over 90 days"}};
        List<Bucket> bs = new ArrayList<>();
        for (String[] n : names) bs.add(new Bucket(n[1], DocumentFormat.money(buckets.getOrDefault(n[0], BigDecimal.ZERO)), !"CURRENT".equals(n[0]) && buckets.getOrDefault(n[0], BigDecimal.ZERO).signum() > 0));
        List<StatementEntry> es = open.stream().map(o -> new StatementEntry(o.number(), DocumentFormat.shortDate(o.invoiceDate()), DocumentFormat.shortDate(o.dueDate()),
                DocumentFormat.money(o.total()), DocumentFormat.money(o.paid()), DocumentFormat.money(o.balance()), o.daysOverdue() > 0)).toList();
        List<Row> bank = new ArrayList<>();
        addIf(bank, "Bank", s.bankName());
        addIf(bank, "Account holder", s.bankAccountHolder());
        addIf(bank, "Account number", s.bankAccountNumber());
        addIf(bank, "Branch code", s.bankBranchCode());
        return new StatementDoc("STATEMENT OF ACCOUNT", "As at " + DocumentFormat.date(asOf), supplier(s), customer(c),
                DocumentFormat.money(totalOutstanding), bs, es, bank, s.terms(), footer(s));
    }

    private static Party supplier(Supplier s) {
        List<String> lines = new ArrayList<>();
        if (has(s.address())) for (String l : s.address().split("\\r?\\n")) if (!l.isBlank()) lines.add(l.trim());
        if (has(s.phone())) lines.add(s.phone());
        if (has(s.email())) lines.add(s.email());
        String tax = has(s.vatNumber()) ? "VAT No. " + s.vatNumber() : null;
        return new Party(s.name(), lines, tax);
    }

    private static Party customer(Customer c) {
        List<String> lines = new ArrayList<>();
        if (has(c.contactName())) lines.add("Attention: " + c.contactName());
        if (has(c.email())) lines.add(c.email());
        if (has(c.phone())) lines.add(c.phone());
        return new Party(c.name(), lines, null);
    }

    private static String footer(Supplier s) {
        List<String> parts = new ArrayList<>();
        parts.add(s.name());
        if (has(s.registrationNumber())) parts.add("Reg. " + s.registrationNumber());
        if (has(s.vatNumber())) parts.add("VAT " + s.vatNumber());
        return String.join(" · ", parts);
    }

    private static void addIf(List<Row> rows, String label, String v) { if (has(v)) rows.add(new Row(label, v)); }
    private static boolean has(String s) { return s != null && !s.isBlank(); }
    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
