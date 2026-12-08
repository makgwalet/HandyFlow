package za.co.handyflow.platform.accountant.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

// Time entries
public record CreateTimeEntryRequest(
        @NotNull UUID clientId,
        UUID practitionerId,
        @NotNull LocalDate entryDate,
        @NotBlank String activityType,
        String description,
        @NotNull @DecimalMin("0.25") @jakarta.validation.constraints.DecimalMax(value = "24", message = "One entry cannot be more than 24 hours") BigDecimal hours,
        @NotNull @jakarta.validation.constraints.PositiveOrZero BigDecimal hourlyRate,
        boolean billable
) {
}
