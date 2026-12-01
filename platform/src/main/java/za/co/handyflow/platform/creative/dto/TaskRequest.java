package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A task's details. On an update every field is replaced, so an empty one is cleared. */
public record TaskRequest(
        UUID milestoneId,
        @NotBlank @Size(max = 255) String title,
        @Size(max = 4000) String description,
        UUID assignedTo,
        LocalDate dueDate,
        @DecimalMin("0") @DecimalMax("9999") BigDecimal estimatedHours
) {}
