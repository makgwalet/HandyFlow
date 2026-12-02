package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Hours worked. {@code billable} empty means billable to the client; false marks internal, non-billable time. {@code userId} empty means the person logging; {@code hourlyRate} empty means the job's default rate. */
public record TimeEntryRequest(
        UUID taskId,
        UUID userId,
        @NotNull LocalDate workDate,
        @NotNull @DecimalMin("0.01") @DecimalMax("24") BigDecimal hours,
        @DecimalMin("0") @DecimalMax("100000") BigDecimal hourlyRate,
        @Size(max = 500) String description,
        Boolean billable
) {
    public TimeEntryRequest(UUID taskId, UUID userId, LocalDate workDate, BigDecimal hours, BigDecimal hourlyRate, String description) {
        this(taskId, userId, workDate, hours, hourlyRate, description, null);
    }
}
