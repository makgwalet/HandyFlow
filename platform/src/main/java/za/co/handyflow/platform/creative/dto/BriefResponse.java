package za.co.handyflow.platform.creative.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code missing} names the required fields still empty (objectives, targetAudience, deliverables); {@code complete} is true when there are none. */
public record BriefResponse(
        UUID jobId, String objectives, String targetAudience, String keyMessage, String tone, String deliverables,
        String referenceNotes, String constraints, String approverName, String approverEmail,
        boolean complete, List<String> missing, Instant updatedAt
) {}
