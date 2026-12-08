package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class RiskAcceptanceDtos {
    private RiskAcceptanceDtos() {}

    public record AcceptanceRequest(@Size(max = 500) String reason, LocalDate acceptedUntil) {}
    public record AcceptanceDecisionRequest(@Size(max = 500) String note) {}
}
