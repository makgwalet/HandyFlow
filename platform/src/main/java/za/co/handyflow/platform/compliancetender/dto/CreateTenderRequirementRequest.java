package za.co.handyflow.platform.compliancetender.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.UUID;

/** {@code mandatory} defaults to true and {@code disqualifying} to false when left out. */
public record CreateTenderRequirementRequest(
        UUID complianceRequirementId, @NotBlank String description, String source, Boolean mandatory, Boolean disqualifying
) {
    public CreateTenderRequirementRequest(UUID complianceRequirementId, String description, String source) {
        this(complianceRequirementId, description, source, null, null);
    }
}
