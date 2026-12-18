package za.co.handyflow.platform.tasks.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateTaskSettingsRequest(@NotNull Boolean dailyDigest) {}
