package za.co.handyflow.platform.bookingagency.dto;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** What the reminder emails have done lately and what they will do next. Built from the bookings and invoices themselves, so nothing is stored twice. */
public record ReminderLogResponse(int days, List<Sent> sent, List<Upcoming> upcoming) {

    /** {@code kind}: BOOKING (reminder to the customer), APPROVAL (nudge to the client) or INVOICE (payment reminder to the client). */
    public record Sent(String kind, Instant at, UUID clientId, String clientName, String reference, String who, String detail) {}

    /** A confirmed booking that has not started. {@code state} is one of SENT, OFF, NO_EMAIL, TOO_CLOSE, WAITING, DUE_NOW. */
    public record Upcoming(UUID clientId, String clientName, String bookingNumber, String customerName, String customerEmail, String offering,
                           LocalDateTime start, String state, String reason, LocalDateTime goesOutFrom, boolean willSend) {}
}
