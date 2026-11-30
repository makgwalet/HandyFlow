package za.co.handyflow.platform.invoicing;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** An issued invoice was voided. Accounting posts the mirror of the invoice's issue journal (source key {@code invoice-voided:{invoiceId}}). */
public record InvoiceVoidedEvent(
        TenantId tenantId,
        UUID invoiceId,
        String invoiceNumber,
        LocalDate voidedOn,
        Instant occurredOn
) implements DomainEvent {}
