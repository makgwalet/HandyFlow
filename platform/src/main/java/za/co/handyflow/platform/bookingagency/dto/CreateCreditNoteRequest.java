package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** The credit, VAT included, and why. */
public record CreateCreditNoteRequest(@NotNull BigDecimal amount, @NotNull String reason) {}
