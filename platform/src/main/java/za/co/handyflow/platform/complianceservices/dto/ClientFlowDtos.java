package za.co.handyflow.platform.complianceservices.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ClientFlowDtos {

    private ClientFlowDtos() {}

    public record Counts(long total, long active, long inactive) {}

    public record OwnerRequest(UUID userId) {}

    public record BulkOwnerRequest(List<UUID> clientIds, UUID userId) {}

    public record BulkRequest(List<UUID> clientIds) {}

    public record BulkFailure(UUID clientId, String client, String message) {}

    /** done = clients the action worked for; detail = a short count line for the action (for example deadlines created). */
    public record BulkResult(int done, int failed, int created, List<BulkFailure> failures) {}

    public record DeadlineItem(UUID id, LocalDate dueDate, String type, String description, String status, boolean overdue) {}

    public record SetupStep(String id, String label, boolean done, String tab) {}

    public record Overview(UUID clientId, UUID ownerUserId, int openDeadlines, int overdueDeadlines, List<DeadlineItem> next, int openRequests,
                           int activeAgreements, LocalDate nextBilling, List<SetupStep> setup, int setupDone) {}
}
