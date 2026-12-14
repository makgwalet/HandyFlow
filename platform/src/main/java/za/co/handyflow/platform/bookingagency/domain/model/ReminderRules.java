package za.co.handyflow.platform.bookingagency.domain.model;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * When a reminder is due. Pure, so the rules can be tested without a database or a clock.
 * Booking reminders: once, in the 24 hours before the booking, never for a booking made in the last 12 hours (the customer has just been told).
 * Invoice reminders: first 3 days after the due date, then every 7 days, at most 3 in all.
 */
public final class ReminderRules {

    private ReminderRules() {}

    public static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    public static final int BOOKING_WINDOW_HOURS = 24;
    public static final int BOOKING_MIN_LEAD_HOURS = 2;
    public static final int BOOKING_MIN_AGE_HOURS = 12;
    public static final int INVOICE_FIRST_AFTER_DAYS = 3;
    public static final int INVOICE_REPEAT_DAYS = 7;
    public static final int INVOICE_MAX_REMINDERS = 3;

    /** A zone name that is empty or wrong falls back to South Africa rather than failing the whole sweep. */
    public static ZoneId zone(String name) {
        if (name == null || name.isBlank()) return SA;
        try { return ZoneId.of(name.trim()); } catch (DateTimeException e) { return SA; }
    }

    public static boolean bookingDue(String status, String email, Instant reminderSentAt, LocalDateTime start, Instant createdAt, String timezone, Instant now) {
        if (!"CONFIRMED".equals(status)) return false;
        if (email == null || email.isBlank()) return false;
        if (reminderSentAt != null) return false;
        if (start == null || now == null) return false;
        if (createdAt != null && createdAt.isAfter(now.minus(Duration.ofHours(BOOKING_MIN_AGE_HOURS)))) return false;
        LocalDateTime local = LocalDateTime.ofInstant(now, zone(timezone));
        return start.isAfter(local.plusHours(BOOKING_MIN_LEAD_HOURS)) && !start.isAfter(local.plusHours(BOOKING_WINDOW_HOURS));
    }

    /** @param lastReminderDate the day the last reminder went out, null if none has */
    public static boolean invoiceDue(String status, BigDecimal total, BigDecimal paid, LocalDate dueDate, int remindersSent, LocalDate lastReminderDate, LocalDate today) {
        if (!"SENT".equals(status) && !"PARTIAL".equals(status) && !"OVERDUE".equals(status)) return false;
        if (total == null || paid == null || total.compareTo(paid) <= 0) return false;
        if (dueDate == null || today == null) return false;
        if (remindersSent >= INVOICE_MAX_REMINDERS) return false;
        if (remindersSent == 0 || lastReminderDate == null) return !today.isBefore(dueDate.plusDays(INVOICE_FIRST_AFTER_DAYS));
        return !today.isBefore(lastReminderDate.plusDays(INVOICE_REPEAT_DAYS));
    }

    /** Which reminder this will be: 1, 2 or 3. */
    public static int stage(int remindersAlreadySent) {
        return Math.min(INVOICE_MAX_REMINDERS, Math.max(0, remindersAlreadySent) + 1);
    }
}
