package za.co.handyflow.platform.invoicing;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Money recovered on a written-off debt. Posted by accounting as Dr Bank (amount), Cr Bad Debts Recovered (amount less the VAT),
 * Cr VAT bad-debt relief (the VAT re-declared, VAT Act s22(2)). Source key {@code invoice-writeoff-recovery:{recoveryId}}.
 */
public record InvoiceWriteOffRecoveredEvent(
        TenantId tenantId,
        UUID invoiceId,
        String invoiceNumber,
        UUID writeOffId,
        UUID recoveryId,
        BigDecimal amount,
        BigDecimal vatAmount,
        UUID bankAccountId,
        LocalDate receivedOn,
        String reference,
        Instant occurredOn
) implements DomainEvent {}
