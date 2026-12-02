package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/** The credit, VAT included, and why. */
public record IssueCreditNoteRequest(@NotNull @Positive BigDecimal amount, @NotBlank String reason) {}
