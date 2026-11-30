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

/** Everything the payment receipt template prints. A receipt confirms money received; it is not a tax invoice. */
public record ReceiptDocumentModel(
        String heading, String dateText, String invoiceNumber,
        Party supplier, Party customer,
        List<Row> detailRows, String amountReceived,
        List<Row> summaryRows, String balanceText, boolean settled,
        String closingNote, String footerLine) {

    public static ReceiptDocumentModel build(InvoiceFacts invoice, TenantDetails tenant, CustomerSummary customer,
                                             BigDecimal amountPaid, LocalDate paidDate,
                                             String paymentMethod, String reference) {
        List<Row> details = new ArrayList<>();
        details.add(new Row("Invoice", invoice.number()));
        details.add(new Row("Payment method", blank(paymentMethod) ? "Not specified" : paymentMethod.trim()));
        if (!blank(reference)) details.add(new Row("Reference", reference.trim()));

        BigDecimal balance = invoice.balanceDue() == null ? BigDecimal.ZERO : invoice.balanceDue();
        List<Row> summary = new ArrayList<>();
        summary.add(new Row("Invoice total", DocumentFormat.money(invoice.total())));
        summary.add(new Row("Total paid to date", DocumentFormat.money(invoice.amountPaid())));
        if (invoice.creditedAmount() != null && invoice.creditedAmount().signum() > 0)
            summary.add(new Row("Credit notes", "− " + DocumentFormat.money(invoice.creditedAmount())));
        if (invoice.writtenOffAmount() != null && invoice.writtenOffAmount().signum() > 0)
            summary.add(new Row("Written off", "− " + DocumentFormat.money(invoice.writtenOffAmount())));

        return new ReceiptDocumentModel(
                "PAYMENT RECEIPT", DocumentFormat.date(paidDate), invoice.number(),
                InvoiceDocumentModel.supplier(tenant), InvoiceDocumentModel.customer(invoice, customer),
                details, DocumentFormat.money(amountPaid),
                summary, DocumentFormat.money(balance), balance.signum() == 0,
                "This receipt confirms payment received. It does not replace the tax invoice.",
                InvoiceDocumentModel.footer(tenant));
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
