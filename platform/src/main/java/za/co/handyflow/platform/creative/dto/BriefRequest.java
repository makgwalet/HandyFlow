package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/** The whole brief. A field left empty is cleared. */
public record BriefRequest(
        @Size(max = 4000) String objectives,
        @Size(max = 4000) String targetAudience,
        @Size(max = 4000) String keyMessage,
        @Size(max = 2000) String tone,
        @Size(max = 4000) String deliverables,
        @Size(max = 4000) String referenceNotes,
        @Size(max = 4000) String constraints,
        @Size(max = 255) String approverName,
        @Email @Size(max = 255) String approverEmail
) {}
