package za.co.handyflow.platform.insurance.dto;

import java.time.Instant;
import java.util.UUID;

public record InsPolicyEventResponse(UUID id, String eventType, String summary, String oldValue, String newValue, String actorName, Instant createdAt) {}
