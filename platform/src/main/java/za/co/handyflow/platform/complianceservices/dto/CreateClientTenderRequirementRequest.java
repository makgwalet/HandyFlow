package za.co.handyflow.platform.complianceservices.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.UUID;

/** {@code mandatory} defaults to true and {@code disqualifying} to false when left out. */
public record CreateClientTenderRequirementRequest(
        UUID clientRequirementId, @NotBlank String description, String source, Boolean mandatory, Boolean disqualifying
) {
    public CreateClientTenderRequirementRequest(UUID clientRequirementId, String description, String source) {
        this(clientRequirementId, description, source, null, null);
    }
}
