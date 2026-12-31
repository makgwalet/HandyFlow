package za.co.handyflow.platform.warehousing.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import za.co.handyflow.platform.accounting.application.InvoicePayments;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** {@code bankAccountId} may be empty: the payment is kept, and shows in Accounting's posting problems. The same {@code idempotencyKey} twice is one payment. */
public record RecordInvoicePaymentRequest(@NotNull @Positive BigDecimal amount, @NotNull LocalDate paidDate, UUID bankAccountId, @Size(max = 30) String method, @Size(max = 100) String reference,
                     @NotNull @Size(max = 80) String idempotencyKey) {
    public InvoicePayments.Received received() { return new InvoicePayments.Received(amount, paidDate, bankAccountId, method, reference, idempotencyKey); }
}
