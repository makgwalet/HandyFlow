package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;

public record TaskStatusRequest(@NotBlank String status) {}
