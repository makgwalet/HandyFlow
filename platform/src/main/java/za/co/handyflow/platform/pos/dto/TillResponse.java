package za.co.handyflow.platform.pos.dto;

import java.time.Instant;
import java.util.UUID;

public record TillResponse(UUID id, String code, String name, boolean active, Instant createdAt) {}
