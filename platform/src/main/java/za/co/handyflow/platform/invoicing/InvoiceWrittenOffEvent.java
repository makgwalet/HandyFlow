package za.co.handyflow.platform.invoicing;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An approved bad-debt write-off. Posted by accounting as Dr Bad Debts (amount excluding the VAT claimed back), Dr VAT bad-debt relief
 * (the VAT, when the company can claim it), Cr Accounts Receivable (the full amount). Source key {@code invoice-writeoff:{invoiceId}:{seq}}.
 */
public record InvoiceWrittenOffEvent(
        TenantId tenantId,
        UUID invoiceId,
        String invoiceNumber,
        UUID writeOffId,
        int seq,
        BigDecimal amount,
        BigDecimal vatAmount,
        LocalDate writtenOffOn,
        Instant occurredOn
) implements DomainEvent {}
