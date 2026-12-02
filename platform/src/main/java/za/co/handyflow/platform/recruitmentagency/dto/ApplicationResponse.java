package za.co.handyflow.platform.recruitmentagency.dto;

import java.time.Instant;
import java.util.UUID;

public record ApplicationResponse(
        UUID id, UUID requisitionId, UUID candidateId, String candidateName, String candidateTitle,
        String stage, String source, Integer screeningScore, String screeningNotes, String rejectionReason,
        UUID placementId, Instant createdAt, Instant updatedAt
) {}
