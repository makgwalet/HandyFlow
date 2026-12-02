package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;

public record TerminateAgreementRequest(@NotBlank String reason) {}
