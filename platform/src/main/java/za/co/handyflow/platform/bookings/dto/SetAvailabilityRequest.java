package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.util.UUID;

public record SetAvailabilityRequest(
        UUID staffId,          // null = whole business
        @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(6) int dayOfWeek,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime
) {}