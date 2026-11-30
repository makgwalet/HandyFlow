package za.co.handyflow.platform.invoicing.application.internal;

import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentParts.Party;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything the statement of account template prints: ageing buckets, the invoices in the period and totals.
 * and the account activity: every dated movement with the balance after it.
 */
public record StatementDocumentModel(
        String heading, String generatedText, String periodText,
        Party supplier, Party customer,
        String totalOutstanding,
        List<Bucket> buckets,
        List<Entry> entries,
        List<Row> totalRows,
        boolean anyEstimatedDueDate,
        String ledgerOpening, List<Activity> activity, String ledgerClosing, String ledgerNote,
        String closingNote, String footerLine) {

    /** One dated movement on the account; debit and credit are blank when they do not apply. */
    public record Activity(String date, String type, String ref, String description, String debit, String credit, String balance) {}

    public record LedgerRowFacts(LocalDate date, String type, String ref, String description, BigDecimal debit, BigDecimal credit, BigDecimal balance) {}

    /** {@code reconciles} is null when the statement could not be checked against the invoices. */
    public record LedgerFacts(BigDecimal opening, List<LedgerRowFacts> rows, BigDecimal closing, Boolean reconciles) {}

    /** One ageing column; {@code warn} is true for an overdue bucket that holds money. */
    public record Bucket(String label, String amount, boolean warn) {}

    /** One invoice row; {@code warn} is true when it is overdue and unpaid. */
    public record Entry(String number, String issued, String due, String total, String paid,
                        String credited, String balance, boolean warn, boolean estimated) {}

    public record LineFacts(String number, LocalDate issued, LocalDate due, boolean dueEstimated, long daysOverdue,
                            BigDecimal total, BigDecimal paid, BigDecimal credited, BigDecimal balance) {}

    public record Facts(String customerName, String customerEmail, LocalDate from, LocalDate to,
                        BigDecimal current, BigDecimal d1to30, BigDecimal d31to60, BigDecimal d61to90, BigDecimal d90plus,
                        BigDecimal billed, BigDecimal paid, BigDecimal credited, BigDecimal outstanding,
                        List<LineFacts> lines, LedgerFacts ledger) {
        /** Without account activity (the invoice list alone). */
        public Facts(String customerName, String customerEmail, LocalDate from, LocalDate to,
                     BigDecimal current, BigDecimal d1to30, BigDecimal d31to60, BigDecimal d61to90, BigDecimal d90plus,
                     BigDecimal billed, BigDecimal paid, BigDecimal credited, BigDecimal outstanding, List<LineFacts> lines) {
            this(customerName, customerEmail, from, to, current, d1to30, d31to60, d61to90, d90plus, billed, paid, credited, outstanding, lines, null);
        }
    }

    public boolean hasEntries() { return !entries.isEmpty(); }

    public boolean hasActivity() { return !activity.isEmpty() || ledgerOpening != null; }

    public boolean hasLedgerOpening() { return ledgerOpening != null; }

    public boolean hasLedgerNote() { return ledgerNote != null; }

    private static String blankZero(BigDecimal v) { return v == null || v.signum() == 0 ? "" : DocumentFormat.money(v); }

    public static StatementDocumentModel build(Facts s, TenantDetails tenant, LocalDate today) {
        String period = (s.from() != null ? DocumentFormat.shortDate(s.from()) : "All time")
                + " – " + (s.to() != null ? DocumentFormat.shortDate(s.to()) : "present");

        List<Bucket> buckets = List.of(
                new Bucket("Current", DocumentFormat.money(s.current()), false),
                bucket("1–30 days", s.d1to30()),
                bucket("31–60 days", s.d31to60()),
                bucket("61–90 days", s.d61to90()),
                bucket("90+ days", s.d90plus()));

        List<Entry> entries = new ArrayList<>();
        boolean anyEstimate = false;
        for (LineFacts l : s.lines()) {
            boolean warn = l.daysOverdue() > 0 && l.balance().signum() > 0;
            anyEstimate |= l.dueEstimated();
            entries.add(new Entry(l.number(), DocumentFormat.shortDate(l.issued()),
                    l.due() == null ? "—" : DocumentFormat.shortDate(l.due()) + (l.dueEstimated() ? " (est.)" : ""),
                    DocumentFormat.money(l.total()), DocumentFormat.money(l.paid()), DocumentFormat.money(l.credited()),
                    DocumentFormat.money(l.balance()), warn, l.dueEstimated()));
        }

        Party customer = new Party(s.customerName() == null ? "Customer" : s.customerName(),
                s.customerEmail() == null || s.customerEmail().isBlank() ? List.of() : List.of(s.customerEmail()), null);

        List<Activity> activity = new ArrayList<>();
        String opening = null, closing = null, note = null;
        if (s.ledger() != null) {
            for (LedgerRowFacts r : s.ledger().rows()) {
                activity.add(new Activity(DocumentFormat.shortDate(r.date()), r.type(), r.ref() == null ? "" : r.ref(), r.description() == null ? "" : r.description(),
                        blankZero(r.debit()), blankZero(r.credit()), DocumentFormat.money(r.balance())));
            }
            if (s.from() != null) opening = DocumentFormat.money(s.ledger().opening());
            closing = DocumentFormat.money(s.ledger().closing());
            if (Boolean.FALSE.equals(s.ledger().reconciles())) {
                note = "Some older payments or adjustments may not be itemised above. The amount outstanding at the top of this statement is the amount owing.";
            }
        }

        return new StatementDocumentModel(
                "STATEMENT OF ACCOUNT", DocumentFormat.date(today), period,
                InvoiceDocumentModel.supplier(tenant), customer,
                DocumentFormat.money(s.outstanding()), buckets, entries,
                List.of(new Row("Total billed", DocumentFormat.money(s.billed())),
                        new Row("Total paid", DocumentFormat.money(s.paid())),
                        new Row("Total credited", DocumentFormat.money(s.credited()))),
                anyEstimate,
                opening, List.copyOf(activity), closing, note,
                "Please pay any outstanding balance at your earliest convenience. Contact us with any questions about this statement.",
                InvoiceDocumentModel.footer(tenant));
    }

    private static Bucket bucket(String label, BigDecimal amount) {
        return new Bucket(label, DocumentFormat.money(amount), amount != null && amount.signum() > 0);
    }
}
