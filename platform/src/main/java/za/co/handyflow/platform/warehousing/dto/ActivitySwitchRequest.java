package za.co.handyflow.platform.warehousing.dto;

import jakarta.validation.constraints.NotNull;

public record ActivitySwitchRequest(@NotNull Boolean enabled, String reason) {}
