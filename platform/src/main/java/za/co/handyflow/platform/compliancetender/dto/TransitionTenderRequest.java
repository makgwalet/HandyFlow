package za.co.handyflow.platform.compliancetender.dto;

import jakarta.validation.constraints.NotBlank;

/** {@code overrideReason} is only read when submitting: the reason for going ahead although the submission checks found issues. */
public record TransitionTenderRequest(@NotBlank String newStatus, String overrideReason) {
    public TransitionTenderRequest(String newStatus) { this(newStatus, null); }
}
