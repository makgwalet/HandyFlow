package za.co.handyflow.platform.tasks.dto;

import java.time.Instant;
import java.util.UUID;

public record TaskActivityResponse(UUID id, UUID actorId, String actorName, String kind, String detail, Instant createdAt) {}
