package za.co.handyflow.platform.bookings.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * When a customer is reminded. Pure.
 * One reminder, in the last 24 hours before the appointment, for a booking that is still live (waiting or confirmed). Not for one made in the
 * last 12 hours (the customer has just been told), and not when the appointment is less than an hour away (too late to act on).
 */
public final class BookingReminderRules {

    private BookingReminderRules() {}

    public static final int WINDOW_HOURS = 24;
    public static final int MIN_AGE_HOURS = 12;
    public static final int MIN_LEAD_MINUTES = 60;

    /** @param nowLocal the time now on the business's clock; {@code start} is the booking's wall-clock start on the same clock. */
    public static boolean due(String status, String email, boolean alreadySent, LocalDateTime start, LocalDateTime nowLocal, Instant createdAt, Instant now) {
        if (!"PENDING".equals(status) && !"CONFIRMED".equals(status)) return false;
        if (alreadySent || email == null || email.isBlank() || start == null || nowLocal == null) return false;
        long minutesAway = Duration.between(nowLocal, start).toMinutes();
        if (minutesAway < MIN_LEAD_MINUTES || minutesAway > WINDOW_HOURS * 60L) return false;
        return createdAt == null || now == null || Duration.between(createdAt, now).toHours() >= MIN_AGE_HOURS;
    }
}
