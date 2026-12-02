package za.co.handyflow.platform.desk.dto;

import za.co.handyflow.platform.desk.domain.model.DeskCatalogueForm;

import java.util.List;
import java.util.UUID;

/** A catalogue item as staff see it. */
public record CatalogueItemDto(
        UUID id, String name, String description, UUID categoryId, String ticketType,
        String impact, String urgency, List<DeskCatalogueForm.Field> form,
        boolean requiresApproval, UUID approverId, String approverName,
        boolean portalVisible, boolean active, int sortOrder) {}
