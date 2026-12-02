package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.desk.domain.model.DeskCatalogueForm;

import java.util.List;
import java.util.UUID;

public record CatalogueItemRequest(
        @NotBlank @Size(max = 150) String name,
        @Size(max = 1000) String description,
        UUID categoryId,
        String ticketType,
        String impact,
        String urgency,
        List<DeskCatalogueForm.Field> form,
        boolean requiresApproval,
        UUID approverId,
        boolean portalVisible,
        Boolean active,
        Integer sortOrder) {}
