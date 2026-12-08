package za.co.handyflow.platform.fleet.dto;

import java.time.Instant;
import java.util.UUID;

public record OdometerCorrectionResponse(UUID id, UUID vehicleId, int previousOdometer, int correctedOdometer, String reason, UUID correctedBy, Instant correctedAt) {}
