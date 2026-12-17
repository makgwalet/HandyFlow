package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A sale on account and where its invoice stands. {@code state} is null when no attempt was made. POS keeps the link, never a balance. */
public record AccountInvoiceRow(UUID saleId, String transactionNumber, Instant soldAt, UUID customerId, String customerName,
                                BigDecimal total, String state, String invoiceNumber, String note) {}
