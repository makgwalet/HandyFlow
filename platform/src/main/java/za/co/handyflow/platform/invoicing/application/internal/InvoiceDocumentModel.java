package za.co.handyflow.platform.invoicing.application.internal;

import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentParts.Line;
import za.co.handyflow.platform.shared.document.DocumentParts.Party;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything the invoice template prints, as ready-to-place text. Built by plain code from the invoice,
 * the supplier and the customer, so the wording and the sums are unit-tested without a PDF engine.
 *
 * <p>Compared with the iText version: a tax invoice no longer prints its payment status; an invoice with
 * no due date says "Due on receipt" instead of inventing one; the terms are the tenant's own words or
 * absent, never a default that could disagree with the due date; title and notes are printed.
 */
public record InvoiceDocumentModel(
        String heading, String number, String dateText, String dueText,
        String title, String notes,
        boolean showVat,
        Party supplier, Party customer,
        List<Line> lines,
        List<Row> totalRows, String totalLabel, String totalText,
        List<Row> adjustmentRows,
        String dueLabel, String dueAmount,
        List<Row> bankRows, String terms,
        String footerLine, String customerReference) {

    public boolean hasCustomerReference() { return customerReference != null && !customerReference.isBlank(); }
    public boolean hasTitle()      { return title != null && !title.isBlank(); }
    public boolean hasNotes()      { return notes != null && !notes.isBlank(); }
    public boolean hasBank()       { return !bankRows.isEmpty(); }
    public boolean hasTerms()      { return terms != null && !terms.isBlank(); }
    public boolean hasAdjustments(){ return !adjustmentRows.isEmpty(); }

    public static InvoiceDocumentModel build(InvoiceFacts invoice, TenantDetails tenant, CustomerSummary customer,
                                             LocalDate issueDate, LocalDate dueDate) {
        boolean vendor = tenant.vatNumber() != null && !tenant.vatNumber().isBlank();
        boolean issued = invoice.status() != null && invoice.status() != InvoiceStatus.DRAFT;
        boolean voided = invoice.status() == InvoiceStatus.CANCELLED;
        // A voided invoice is no longer a tax invoice; it is kept (and can be reprinted) marked VOID.
        String heading = voided ? "VOID INVOICE" : TaxDocumentRules.invoiceHeading(issued, vendor);

        boolean anyVat = invoice.vatTotal() != null && invoice.vatTotal().signum() != 0;
        boolean showVat = vendor || anyVat;

        List<Line> lines = lines(invoice.items());
        List<Row> totals = totalRows(invoice, showVat);

        List<Row> adjustments = new ArrayList<>();
        addIfPositive(adjustments, "Paid", invoice.amountPaid(), true);
        addIfPositive(adjustments, "Credit notes", invoice.creditedAmount(), true);
        addIfPositive(adjustments, "Written off", invoice.writtenOffAmount(), true);

        BigDecimal balance = invoice.balanceDue();
        boolean settled = issued && balance.signum() == 0;
        String dueLabel = voided ? "Voided" : settled ? "Paid in full"
                : dueDate != null ? "Amount due by " + DocumentFormat.shortDate(dueDate) : "Amount due on receipt";

        List<Row> bank = new ArrayList<>();
        if (notBlank(tenant.bankName())) {
            bank.add(new Row("Bank", tenant.bankName()));
            bank.add(new Row("Account name", tenant.companyName()));
            if (notBlank(tenant.bankAccount())) bank.add(new Row("Account no.", tenant.bankAccount()));
            if (notBlank(tenant.bankBranch()))  bank.add(new Row("Branch code", tenant.bankBranch()));
            bank.add(new Row("Reference", invoice.number()));
        }

        return new InvoiceDocumentModel(
                heading, invoice.number(),
                DocumentFormat.date(issueDate),
                dueDate != null ? DocumentFormat.date(dueDate) : "On receipt",
                invoice.title(), invoice.notes(),
                showVat,
                supplier(tenant), customer(invoice, customer),
                lines, totals, "Total (" + DocumentFormat.currencyCode() + ")", DocumentFormat.money(invoice.total()),
                adjustments, dueLabel, DocumentFormat.money(balance),
                bank, tenant.paymentTerms(),
                footer(tenant), invoice.customerReference());
    }

    static List<Line> lines(List<InvoiceFacts.Item> items) {
        List<Line> lines = new ArrayList<>();
        for (InvoiceFacts.Item li : items) {
            lines.add(new Line(nvl(li.description()), DiscountRules.label(li.discountPercent()), nvl(li.unit()),
                    DocumentFormat.qty(li.quantity()),
                    DocumentFormat.number(li.unitPrice(), 2),
                    li.vatRate() == null ? "" : DocumentFormat.percent(li.vatRate()),
                    DocumentFormat.number(li.lineTotal(), 2)));
        }
        return lines;
    }

    /** Subtotal and, when VAT is shown, one VAT row per rate (15% and 0% lines are never merged into one rate). */
    static List<Row> totalRows(InvoiceFacts invoice, boolean showVat) {
        List<Row> totals = new ArrayList<>();
        totals.add(new Row(showVat ? "Subtotal (excl. VAT)" : "Subtotal", DocumentFormat.money(invoice.subtotal())));
        if (showVat) {
            List<TaxDocumentRules.RateTotal> rates = TaxDocumentRules.byRate(invoice.items().stream()
                    .map(li -> new TaxDocumentRules.LineAmount(li.vatRate(), li.lineTotal(), li.vatAmount()))
                    .toList());
            if (rates.size() <= 1) {
                String rate = rates.isEmpty() ? "15" : rates.get(0).rate().toPlainString();
                totals.add(new Row("VAT " + rate + "%", DocumentFormat.money(invoice.vatTotal())));
            } else {
                for (TaxDocumentRules.RateTotal rt : rates) {
                    totals.add(new Row("VAT " + rt.rate().toPlainString() + "% on " + DocumentFormat.money(rt.base()),
                            DocumentFormat.money(rt.vat())));
                }
            }
        }
        return totals;
    }

    static Party supplier(TenantDetails t) {
        List<String> lines = new ArrayList<>();
        String address = TaxDocumentRules.addressText(t.address());
        if (!address.isBlank()) lines.add(address);
        String contact = join(" · ", t.email(), t.phone());
        if (!contact.isBlank()) lines.add(contact);
        return new Party(nvl(t.companyName()), lines, notBlank(t.vatNumber()) ? "VAT No. " + t.vatNumber() : null);
    }

    static Party customer(InvoiceFacts invoice, CustomerSummary c) {
        if (c == null) {
            String name = invoice.customerId() == null
                    ? (notBlank(invoice.walkinName()) ? invoice.walkinName() : "Walk-in client")
                    : "Customer";
            List<String> lines = new ArrayList<>();
            if (notBlank(invoice.walkinAddress())) for (String l : invoice.walkinAddress().split("\\R")) if (notBlank(l)) lines.add(l.trim());
            if (notBlank(invoice.walkinEmail())) lines.add(invoice.walkinEmail());
            if (notBlank(invoice.walkinPhone())) lines.add(invoice.walkinPhone());
            return new Party(name, lines, notBlank(invoice.walkinVatNumber()) ? "VAT No. " + invoice.walkinVatNumber() : null);
        }
        List<String> lines = new ArrayList<>();
        String address = TaxDocumentRules.addressText(c.address());
        if (!address.isBlank()) lines.add(address);
        String contact = join(" · ", c.email(), c.phone());
        if (!contact.isBlank()) lines.add(contact);
        String tax = null;
        if (notBlank(c.taxNumber())) {
            // The CRM field can hold an income-tax number; only a VAT-shaped number is labelled as VAT.
            tax = (TaxDocumentRules.looksLikeVatNumber(c.taxNumber()) ? "VAT No. " : "Tax No. ") + c.taxNumber();
        }
        return new Party(nvl(c.name()), lines, tax);
    }

    static String footer(TenantDetails t) {
        return join(" · ", t.companyName(),
                notBlank(t.vatNumber()) ? "VAT " + t.vatNumber() : null,
                TaxDocumentRules.addressText(t.address()));
    }

    private static void addIfPositive(List<Row> rows, String label, BigDecimal v, boolean minus) {
        if (v != null && v.signum() > 0) {
            rows.add(new Row(label, (minus ? "− " : "") + DocumentFormat.money(v)));
        }
    }

    private static String join(String sep, String... parts) {
        List<String> ok = new ArrayList<>();
        for (String p : parts) if (notBlank(p)) ok.add(p.trim());
        return String.join(sep, ok);
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
    private static String nvl(String s) { return s == null ? "" : s; }
}
