package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;

public record MoveApplicationRequest(@NotBlank String toStage, String reason) {}
