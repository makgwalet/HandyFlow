package za.co.handyflow.platform.pos.application.internal;

import java.time.LocalDate;
import java.util.Optional;

/**
 * POS-6 (B8): when a sale may be voided. A void takes a sale out as if it never happened, so it is only allowed while its shift is still open
 * (or, for a sale outside any shift, on the day it was made). After that the sale is refunded, which shows in the ledger. Pure.
 */
final class PosVoidRules {
    private PosVoidRules() {}

    static final String SHIFT_CLOSED = "This sale belongs to a shift that is already closed, so it can no longer be voided. Refund it instead.";
    static final String NOT_TODAY = "Only a sale made today can be voided. Refund it instead.";
    static final String INVOICE_LINKED = "This account sale has an invoice in Invoicing, so it cannot be voided here. Credit the invoice in Invoicing and refund the sale.";

    static Optional<String> refusal(boolean hasSession, boolean sessionClosed, boolean invoiceLinked, LocalDate madeOn, LocalDate today) {
        if (invoiceLinked) return Optional.of(INVOICE_LINKED);
        if (hasSession) return sessionClosed ? Optional.of(SHIFT_CLOSED) : Optional.empty();
        if (madeOn != null && !madeOn.equals(today)) return Optional.of(NOT_TODAY);
        return Optional.empty();
    }
}
