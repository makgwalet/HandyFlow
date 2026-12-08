package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class PlanChangeRequestDtos {
    private PlanChangeRequestDtos() {}

    /**
     * changeType ADD_ENTRY needs universeEntryId; CHANGE_ENTRY needs entryId. For a change, a null quarter, rationale or status leaves that
     * value as it is.
     */
    public record PlanChangeRequest(@NotBlank String changeType, UUID entryId, UUID universeEntryId, UUID riskAssessmentId,
                                    @Min(1) @Max(4) Integer plannedQuarter, String rationale, String status, @Size(max = 300) String reason) {}

    public record PlanChangeDecisionRequest(@Size(max = 500) String note) {}
}
