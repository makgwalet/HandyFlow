package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

/** The amount received and, optionally, the bank account it was paid into. With a bank account the payment is posted to the ledger. */
public record RecordCommissionInvoicePaymentRequest(
        @NotNull @Positive BigDecimal amount,
        UUID bankAccountId
) {}
