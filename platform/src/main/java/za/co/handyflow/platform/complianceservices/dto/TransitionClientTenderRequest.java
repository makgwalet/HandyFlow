package za.co.handyflow.platform.complianceservices.dto;

import jakarta.validation.constraints.NotBlank;

/** {@code overrideReason} is only used when submitting a tender that still has open requirements: the person says why they are going ahead. */
public record TransitionClientTenderRequest(@NotBlank String newStatus, String overrideReason) {
    public TransitionClientTenderRequest(String newStatus) { this(newStatus, null); }
}
