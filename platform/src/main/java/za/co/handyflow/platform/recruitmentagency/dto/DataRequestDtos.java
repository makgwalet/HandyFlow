package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class DataRequestDtos {
    private DataRequestDtos() {}

    public record AskErasureRequest(@Size(max = 1000) String reason) {}

    public record DecideErasureRequest(@Size(max = 1000) String note) {}

    /** What the candidate sees of their own request. The agency's note is shown so a refusal is explained. */
    public record MyErasureRequest(UUID id, String status, Instant requestedAt, Instant decidedAt, String decisionNote) {}

    /** What the agency sees. A candidate who was erased shows as "Erased candidate". */
    public record ErasureRequestRow(UUID id, UUID candidateId, String candidateName, String status, Instant requestedAt, String reason,
                                    Instant decidedAt, String decidedByName, String decisionNote, int openApplications,
                                    int liveEngagements, String blocker) {}
}
