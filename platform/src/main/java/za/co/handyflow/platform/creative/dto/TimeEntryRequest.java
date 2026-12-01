package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Hours worked. {@code userId} empty means the person logging; {@code hourlyRate} empty means the job's default rate. */
public record TimeEntryRequest(
        UUID taskId,
        UUID userId,
        @NotNull LocalDate workDate,
        @NotNull @DecimalMin("0.01") @DecimalMax("24") BigDecimal hours,
        @DecimalMin("0") @DecimalMax("100000") BigDecimal hourlyRate,
        @Size(max = 500) String description
) {}
