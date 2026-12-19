package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Commission an insurer takes back, from the insurer's own terms. Entered by a person; no formula is assumed. */
public record InsBrokClawbackRequest(@NotNull BigDecimal amount, @NotBlank @Size(max = 200) String reason) {}
