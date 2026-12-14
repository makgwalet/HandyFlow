package za.co.handyflow.platform.bookingagency.dto;

import java.util.UUID;

/** One booking in the "today across all clients" list, with the client it belongs to. */
public record TodayBookingResponse(UUID clientId, String clientName, String clientTimezone, BookingResponse booking) {}
