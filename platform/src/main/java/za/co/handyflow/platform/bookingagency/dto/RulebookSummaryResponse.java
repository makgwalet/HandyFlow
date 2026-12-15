package za.co.handyflow.platform.bookingagency.dto;

import java.time.Instant;
import java.util.UUID;

public record RulebookSummaryResponse(UUID id, int version, String status, Instant updatedAt, Instant decidedAt, String decidedBy, String decidedVia) {}
