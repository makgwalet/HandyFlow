package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class PayDesignDtos {
    private PayDesignDtos() {}

    /** The design as saved, or the defaults when none is saved yet. */
    public record DesignResponse(UUID clientId, String accent, String paper, String fontSize, String footer, boolean employerContributions,
                                 boolean leaveBalances, boolean taxReferences, boolean bankDetails, boolean saved, boolean hasLogo,
                                 String updatedByName, Instant updatedAt) {}

    public record DesignRequest(@NotBlank @Size(max = 7) String accent, @NotBlank @Size(max = 2) String paper, @NotBlank @Size(max = 6) String fontSize,
                                @Size(max = 200) String footer, boolean employerContributions, boolean leaveBalances, boolean taxReferences, boolean bankDetails) {}
}
