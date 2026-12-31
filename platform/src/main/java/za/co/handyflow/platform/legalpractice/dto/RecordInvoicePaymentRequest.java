package za.co.handyflow.platform.legalpractice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Money received on an invoice in the firm's business account. Once the firm's ledger follows issued invoices, {@code paymentDate} and {@code idempotencyKey} are required, and
 * {@code bankAccountId} too where the firm has Accounting. Until then an older screen may leave them out.
 */
public record RecordInvoicePaymentRequest(@NotNull BigDecimal amount, UUID bankAccountId, LocalDate paymentDate, @Size(max = 30) String method,
                                          @Size(max = 100) String reference, @Size(max = 80) String idempotencyKey) {}
