package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Explains, for one booking, what the reminder sweep will do, in words staff can act on. Pure. It follows {@link ReminderRules#bookingDue}
 * exactly (a test keeps the two in step): the reminder goes once, in the 24 hours before the booking, never within 2 hours of the start,
 * and never for a booking made in the last 12 hours. The sweep runs at five past every hour (South African time).
 */
public final class ReminderLogRules {

    private ReminderLogRules() {}

    public enum State { SENT, OFF, NO_EMAIL, TOO_CLOSE, WAITING, DUE_NOW }

    /** {@code goesOutFrom} is when it becomes due (local time of the client); null for states where no reminder will go. */
    public record Forecast(State state, String reason, LocalDateTime goesOutFrom) {
        public boolean willSend() { return state == State.WAITING || state == State.DUE_NOW; }
    }

    /** Only for a CONFIRMED booking that has not started. */
    public static Forecast forecast(boolean clientRemindersOn, String customerEmail, Instant reminderSentAt, LocalDateTime start, Instant createdAt, String timezone, Instant now) {
        if (reminderSentAt != null) return new Forecast(State.SENT, "Reminder already sent.", null);
        if (!clientRemindersOn) return new Forecast(State.OFF, "Customer reminders are switched off for this client.", null);
        if (customerEmail == null || customerEmail.isBlank()) return new Forecast(State.NO_EMAIL, "No email address for the customer, so no reminder can go.", null);
        ZoneId zone = ReminderRules.zone(timezone);
        LocalDateTime local = LocalDateTime.ofInstant(now, zone);
        LocalDateTime latest = start.minusHours(ReminderRules.BOOKING_MIN_LEAD_HOURS);
        if (!start.isAfter(local.plusHours(ReminderRules.BOOKING_MIN_LEAD_HOURS)))
            return new Forecast(State.TOO_CLOSE, "Too close to the start: reminders are not sent in the last " + ReminderRules.BOOKING_MIN_LEAD_HOURS + " hours.", null);
        LocalDateTime windowOpens = start.minusHours(ReminderRules.BOOKING_WINDOW_HOURS);
        LocalDateTime ageOk = createdAt == null ? windowOpens : LocalDateTime.ofInstant(createdAt.plus(Duration.ofHours(ReminderRules.BOOKING_MIN_AGE_HOURS)), zone);
        LocalDateTime from = windowOpens.isAfter(ageOk) ? windowOpens : ageOk;
        if (!from.isBefore(latest))
            return new Forecast(State.TOO_CLOSE, "Booked too close to the start for a reminder: the customer was told when it was made.", null);
        // Due now when "now" is inside [from, ...]; the check in bookingDue is: age ok, start after now+2h, start not after now+24h.
        if (!local.isBefore(from)) return new Forecast(State.DUE_NOW, "Goes out at the next hourly check (five past the hour).", from);
        boolean waitingForAge = ageOk.isAfter(windowOpens);
        return new Forecast(State.WAITING, waitingForAge ? "Booked recently. The customer was just told, so the reminder waits until the booking is 12 hours old." : "Goes out in the 24 hours before the booking.", from);
    }
}
