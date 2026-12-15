package za.co.handyflow.platform.bookingagency.dto;

import java.time.Instant;
import java.util.UUID;

public record InteractionResponse(UUID id, UUID clientId, String channel, String direction, String outcome, String callerName, String callerPhone,
                                  Instant startedAt, int durationSeconds, String notes, String agentName, Instant loggedAt) {}
