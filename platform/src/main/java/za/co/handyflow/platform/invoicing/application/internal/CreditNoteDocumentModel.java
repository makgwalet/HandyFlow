package za.co.handyflow.platform.invoicing.application.internal;

import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentParts.Party;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything the credit note template prints. A credit note shows the supplier and recipient identity,
 * the invoice it corrects, a short explanation and the reduced value and VAT (VAT Act section 21).
 */
public record CreditNoteDocumentModel(
        String heading, String number, String dateText, String invoiceRef,
        String reason, String description,
        boolean showVat,
        Party supplier, Party customer,
        List<Row> rows, String creditAmount,
        String closingNote, String footerLine) {

    /** What a credit note prints, copied from the entity. */
    public record Facts(String number, boolean issued, String reason, String description,
                        BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total) {}

    public boolean hasReason()      { return reason != null && !reason.isBlank(); }
    public boolean hasDescription() { return description != null && !description.isBlank(); }

    public static CreditNoteDocumentModel build(Facts cn, InvoiceFacts invoice, TenantDetails tenant,
                                                CustomerSummary customer, LocalDate creditDate, LocalDate invoiceDate) {
        boolean vendor = tenant.vatNumber() != null && !tenant.vatNumber().isBlank();
        boolean showVat = vendor || (cn.vatTotal() != null && cn.vatTotal().signum() != 0);

        List<Row> rows = new ArrayList<>();
        rows.add(new Row(showVat ? "Subtotal (excl. VAT)" : "Subtotal", DocumentFormat.money(cn.subtotal())));
        if (showVat) rows.add(new Row("VAT", DocumentFormat.money(cn.vatTotal())));

        String invoiceRef = invoice.number() + (invoiceDate != null ? " of " + DocumentFormat.date(invoiceDate) : "");
        return new CreditNoteDocumentModel(
                TaxDocumentRules.creditNoteHeading(cn.issued()), cn.number(),
                creditDate != null ? DocumentFormat.date(creditDate) : "Not yet issued",
                invoiceRef, cn.reason(), cn.description(), showVat,
                InvoiceDocumentModel.supplier(tenant), InvoiceDocumentModel.customer(invoice, customer),
                rows, DocumentFormat.money(cn.total()),
                "This credit note reduces the amount owed on the invoice above. It is not itself a cash refund.",
                InvoiceDocumentModel.footer(tenant));
    }
}
