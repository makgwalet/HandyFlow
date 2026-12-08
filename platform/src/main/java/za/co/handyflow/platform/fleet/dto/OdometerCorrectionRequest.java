package za.co.handyflow.platform.fleet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record OdometerCorrectionRequest(
        @NotNull Integer odometer,
        @NotBlank @Size(max = 1000) String reason
) {}
