package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * A4: where the invoice for one sale on account stands, read from Invoicing at the moment of asking. POS keeps no balance; nothing here is stored.
 * {@code invoiceStatus}, {@code paid}, {@code credited} and {@code owing} are null when there is no linked invoice or Invoicing could not be read
 * (then {@code note} says which).
 */
public record AccountInvoiceStatus(UUID saleId, String transactionNumber, String state, String invoiceNumber, String invoiceStatus,
                                   BigDecimal invoiceTotal, BigDecimal paid, BigDecimal credited, BigDecimal owing, String note) {}
