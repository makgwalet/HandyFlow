package za.co.handyflow.platform.invoicing;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A write-off undone while its VAT period was still open. Accounting reverses the write-off journal (source key {@code invoice-writeoff:{invoiceId}:{seq}}). */
public record InvoiceWriteOffReversedEvent(
        TenantId tenantId,
        UUID invoiceId,
        String invoiceNumber,
        UUID writeOffId,
        int seq,
        BigDecimal amount,
        BigDecimal vatAmount,
        LocalDate reversedOn,
        Instant occurredOn
) implements DomainEvent {}
