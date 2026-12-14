package za.co.handyflow.platform.bookings.dto;

import java.time.LocalTime;
import java.util.UUID;

/** One row of working hours. staffId null = the business as a whole. */
public record AvailabilityResponse(UUID id, UUID staffId, int dayOfWeek, LocalTime startTime, LocalTime endTime) {}
