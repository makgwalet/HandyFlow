package za.co.handyflow.platform.invoicing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Credit either an amount (ex VAT) or chosen invoice lines with the quantity of each; lines win when both are sent. */
public record CreateCreditNoteRequest(
        @NotBlank String reason,
        String description,
        @DecimalMin("0.01") BigDecimal amount,             // ex-VAT amount to credit; not needed when lines are given
        BigDecimal vatRate,                                // the invoice's own rate if null
        @Valid @Size(max = 100) List<LineRef> lines
) {
    public record LineRef(@NotNull UUID lineItemId, @NotNull @DecimalMin("0.0001") BigDecimal quantity) {}

    /** Compatibility for callers that credit an amount. */
    public CreateCreditNoteRequest(String reason, String description, BigDecimal amount, BigDecimal vatRate) {
        this(reason, description, amount, vatRate, null);
    }
}
