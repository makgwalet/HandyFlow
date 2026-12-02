package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Hours (for an hourly freelancer) or days (for a daily one) worked. {@code billable} defaults to true. */
public record FreelancerEntryRequest(
        @NotNull LocalDate workDate,
        @NotNull BigDecimal units,
        @Size(max = 500) String description,
        Boolean billable
) {}
