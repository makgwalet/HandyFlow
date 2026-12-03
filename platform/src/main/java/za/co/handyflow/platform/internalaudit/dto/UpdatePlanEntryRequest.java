package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** New values for a plan entry. A null status leaves the status as it is. The reason is required once the plan is approved. */
public record UpdatePlanEntryRequest(
        @Min(1) @Max(4) Integer plannedQuarter,
        String rationale,
        String status,
        @Size(max = 300) String reason
) {}
