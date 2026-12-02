package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateDeskSettingsRequest(@NotBlank String operatingProfile) {}
