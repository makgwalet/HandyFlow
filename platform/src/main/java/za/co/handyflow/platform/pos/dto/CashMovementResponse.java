package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CashMovementResponse(UUID id, UUID sessionId, String type, BigDecimal amount, String reason,
                                   String createdByName, Instant createdAt) {}
