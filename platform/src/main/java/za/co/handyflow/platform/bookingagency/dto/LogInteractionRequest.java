package za.co.handyflow.platform.bookingagency.dto;

import java.time.Instant;

/** One contact handled for a client. {@code InteractionRules.problem} says what is wrong, in words the person can act on. */
public record LogInteractionRequest(String channel, String direction, String outcome, String callerName, String callerPhone,
                                    Instant startedAt, Integer durationMinutes, String notes) {}
