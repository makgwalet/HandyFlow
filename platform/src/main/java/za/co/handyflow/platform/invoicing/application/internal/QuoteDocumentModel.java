package za.co.handyflow.platform.invoicing.application.internal;

import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentParts.Line;
import za.co.handyflow.platform.shared.document.DocumentParts.Party;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;

import java.time.LocalDate;
import java.util.List;

/**
 * Everything the quotation template prints. "Valid until" is the quote's real expiry (set when it is sent);
 * before it is sent the document says how long it will stay valid instead of guessing a date.
 */
public record QuoteDocumentModel(
        String heading, String number, String dateText, String validUntilText,
        String title, String notes,
        boolean showVat,
        Party supplier, Party customer,
        List<Line> lines, List<Row> totalRows, String totalLabel, String totalText,
        String acceptText, String contactEmail, String terms,
        String footerLine) {

    public boolean hasTitle()        { return title != null && !title.isBlank(); }
    public boolean hasNotes()        { return notes != null && !notes.isBlank(); }
    public boolean hasContactEmail() { return contactEmail != null && !contactEmail.isBlank(); }
    public boolean hasTerms()        { return terms != null && !terms.isBlank(); }

    /** Facts about the quote; items reuse the invoice line shape. */
    public record Facts(java.util.UUID customerId, String number, boolean draft, String title, String notes,
                        java.math.BigDecimal subtotal, java.math.BigDecimal vatTotal, java.math.BigDecimal total,
                        String walkinName, String walkinEmail, String walkinPhone,
                        List<InvoiceFacts.Item> items) {}

    public static QuoteDocumentModel build(Facts q, TenantDetails tenant, CustomerSummary customer,
                                           LocalDate quoteDate, LocalDate validUntil) {
        boolean vendor = tenant.vatNumber() != null && !tenant.vatNumber().isBlank();
        boolean showVat = vendor || (q.vatTotal() != null && q.vatTotal().signum() != 0);

        // The invoice helpers only need these figures, so a quote is shaped as invoice facts for them.
        InvoiceFacts shape = new InvoiceFacts(q.customerId(), q.number(), null, q.title(), q.notes(),
                q.subtotal(), q.vatTotal(), q.total(), null, null, null, null,
                q.walkinName(), q.walkinEmail(), q.walkinPhone(), q.items());

        return new QuoteDocumentModel(
                q.draft() ? "DRAFT QUOTATION" : "QUOTATION", q.number(),
                DocumentFormat.date(quoteDate),
                validUntil != null ? DocumentFormat.date(validUntil) : "30 days from the date it is sent",
                q.title(), q.notes(), showVat,
                InvoiceDocumentModel.supplier(tenant), InvoiceDocumentModel.customer(shape, customer),
                InvoiceDocumentModel.lines(q.items()), InvoiceDocumentModel.totalRows(shape, showVat),
                "Quote total (" + DocumentFormat.currencyCode() + ")", DocumentFormat.money(q.total()),
                "Reply to this quote by email or contact us to go ahead. Once accepted, an invoice will be issued.",
                tenant.email(), tenant.paymentTerms(),
                InvoiceDocumentModel.footer(tenant));
    }
}
