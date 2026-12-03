package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Management's response. position (ACCEPTED, PARTLY_ACCEPTED, DISAGREED) and responderId (the manager the response is from) are
 * optional so older callers keep working; the Internal Audit screen always sends a position.
 */
public record RecordManagementResponseRequest(@NotBlank @Size(max = 2000) String response, String position, UUID responderId) {}
