package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

/** parentId, entityType, owners and auditFrequencyMonths are optional (V1097). On update they replace what is stored; entityType null keeps the current one. */
public record CreateUniverseEntryRequest(
        @NotBlank String name,
        String description,
        String processArea,
        String glAccountGroup,
        UUID parentId,
        String entityType,
        UUID businessOwnerId,
        UUID riskOwnerId,
        Integer auditFrequencyMonths
) {}
