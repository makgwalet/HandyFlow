package za.co.handyflow.platform.fleet.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.List;

/** Tracker odometer sync: the setting, and the vehicles whose tracker reading is not being used. */
public final class OdometerSyncDtos {
    private OdometerSyncDtos() {}

    public record Update(boolean enabled, @Min(50) @Max(20000) int maxJumpKm) {}

    public record Mismatch(java.util.UUID vehicleId, String registration, int vehicleKm, int trackerKm, String outcome, String message) {}

    public record Status(boolean enabled, int maxJumpKm, List<Mismatch> mismatches) {}
}
