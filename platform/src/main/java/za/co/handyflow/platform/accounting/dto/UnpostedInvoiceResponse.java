package za.co.handyflow.platform.accounting.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Issued invoices that have no issuance journal in the ledger: the usual reason Accounts Receivable is lower than the invoices. */
public record UnpostedInvoiceResponse(List<Line> invoices, long totalCount, BigDecimal totalAmount, boolean cut, String note) {

    /** {@code queued} is true when the posting already sits in Posting problems and only needs retrying. */
    public record Line(UUID invoiceId, String invoiceNumber, String customer, LocalDate issuedOn, BigDecimal total, boolean queued) {}
}
