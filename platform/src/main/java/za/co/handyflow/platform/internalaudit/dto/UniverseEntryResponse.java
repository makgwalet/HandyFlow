package za.co.handyflow.platform.internalaudit.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record UniverseEntryResponse(
        UUID id, String name, String description, String processArea, String glAccountGroup,
        LocalDate lastAuditDate, boolean active, Instant createdAt,
        // Convenience: the latest risk assessment's finalAuditRisk, if
        // one exists — null when a universe entry has never been
        // assessed. Saves the frontend a second round trip per entry
        // when just listing the universe with its current risk level.
        String currentRiskLevel,
        // V1097: where the area sits, what kind of area it is, who owns it, and when it is next due.
        UUID parentId, String entityType, UUID businessOwnerId, UUID riskOwnerId,
        Integer auditFrequencyMonths, LocalDate nextReviewDate,
        // V1130: what the risk register says about this area (open risks, residual rating when recorded). Advice only.
        String registerRiskLevel, int registerRiskCount, boolean registerHigher
) {}
