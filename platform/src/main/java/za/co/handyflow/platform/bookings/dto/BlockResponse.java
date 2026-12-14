package za.co.handyflow.platform.bookings.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/** A blocked day or stretch of time. No times = the whole day. staffId null = everyone. */
public record BlockResponse(UUID id, UUID staffId, LocalDate blockDate, LocalTime startTime, LocalTime endTime, String reason) {}
