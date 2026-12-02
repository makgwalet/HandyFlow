package za.co.handyflow.platform.desk.dto;

import za.co.handyflow.platform.desk.domain.model.DeskCatalogueForm;

import java.util.List;
import java.util.UUID;

/** What the anonymous portal may see of a catalogue item: no approver, no internal settings. */
public record PortalCatalogueItemDto(UUID id, String name, String description, boolean needsApproval,
                                     List<DeskCatalogueForm.Field> form) {}
