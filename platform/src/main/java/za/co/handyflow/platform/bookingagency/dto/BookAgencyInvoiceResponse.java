package za.co.handyflow.platform.bookingagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record BookAgencyInvoiceResponse(
        UUID id, String invoiceNumber, String description, LocalDate periodStart, LocalDate periodEnd,
        LocalDate invoiceDate, LocalDate dueDate, BigDecimal subtotal, BigDecimal vatAmount,
        BigDecimal total, BigDecimal amountPaid, BigDecimal amountCredited, BigDecimal balance, String status,
        Instant sentAt, Instant paidAt, String voidReason,
        /** What a credit note can still be made for: the total less credit notes already made (what was paid does not matter). Null in the portal. */
        BigDecimal creditable,
        String vatType, BigDecimal vatRate, String vatReason
) {}