package za.co.handyflow.platform.tasks.dto;

import java.time.Instant;
import java.util.UUID;

public record BoardAuditResponse(UUID id, UUID userId, String userName, String kind, String detail, Instant createdAt) {}
