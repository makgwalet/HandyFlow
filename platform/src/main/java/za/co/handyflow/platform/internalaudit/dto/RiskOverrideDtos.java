package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class RiskOverrideDtos {
    private RiskOverrideDtos() {}

    public record OverrideChangeRequest(@NotBlank String requestedRisk, @Size(max = 500) String reason) {}
    public record OverrideDecisionRequest(@Size(max = 500) String note) {}
}
