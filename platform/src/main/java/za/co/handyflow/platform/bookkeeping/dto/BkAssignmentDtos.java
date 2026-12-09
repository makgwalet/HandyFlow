package za.co.handyflow.platform.bookkeeping.dto;

import java.time.Instant;
import java.util.UUID;

public final class BkAssignmentDtos {
    private BkAssignmentDtos() {}

    public record Assignment(UUID id, UUID clientId, UUID userId, String userName, String role, Instant assignedAt) {}

    public record AssignRequest(UUID userId, String role) {}
}
