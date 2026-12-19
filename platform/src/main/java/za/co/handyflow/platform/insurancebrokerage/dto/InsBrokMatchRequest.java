package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record InsBrokMatchRequest(@NotNull UUID expectedId) {}
