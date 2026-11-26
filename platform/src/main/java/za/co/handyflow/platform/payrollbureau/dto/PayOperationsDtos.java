package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayOperationsDtos {
    private PayOperationsDtos() {}

    public record Staff(UUID userId, String name, String email) {}

    public record AssignmentRequest(UUID consultantUserId, UUID reviewerUserId) {}

    public record SlaRequest(
            @Size(max = 60) String servicePackage,
            @Min(0) @Max(60) Integer inputsDays,
            @Min(0) @Max(60) Integer reviewDays,
            @Min(0) @Max(60) Integer approvalDays) {}

    public record ActivateRequest(boolean acknowledgeIncomplete, @Size(max = 500) String note) {}

    public record ServiceTerms(UUID clientId, UUID consultantUserId, String consultantName, UUID reviewerUserId, String reviewerName,
                          String servicePackage, Integer inputsDays, Integer reviewDays, Integer approvalDays,
                          String status, boolean onboarding, java.time.Instant activatedAt, String onboardingNote) {}

    public record Step(String key, String label, boolean required, boolean done, String hint) {}

    public record Onboarding(UUID clientId, boolean onboarding, boolean complete, String summary, List<Step> steps) {}

    public record RunSla(UUID runId, String runNumber, LocalDate payDate, String runStatus,
                         String inputs, String review, String approval, LocalDate reviewCutoff, LocalDate approvalCutoff) {}

    public record ClientSla(UUID clientId, String clientName, String servicePackage, List<RunSla> runs) {}

    public record Breach(UUID clientId, String clientName, String consultantName, UUID runId, String runNumber,
                         LocalDate payDate, String step, LocalDate cutoff) {}

    public record ConsultantLoad(UUID userId, String name, int clients, int employees, int openRuns, int slaBreaches,
                                 int overdueDeadlines, int onboardingClients) {}

    public record Workload(LocalDate today, List<ConsultantLoad> consultants, List<Breach> breaches,
                           int unassignedClients, int onboardingClients) {}
}
