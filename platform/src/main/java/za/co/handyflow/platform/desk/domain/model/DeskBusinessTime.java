package za.co.handyflow.platform.desk.domain.model;

import java.time.*;
import java.util.Set;

/**
 * Working-time arithmetic for SLA deadlines. Pure: no database, no clock.
 * Works in whole seconds inside the company's time zone, so daylight-saving changes are handled by the zone rules.
 */
public final class DeskBusinessTime {

    private static final int MAX_DAYS = 3650;

    private DeskBusinessTime() {}

    public record Calendar(ZoneId zone, LocalTime start, LocalTime end, Set<DayOfWeek> days, Set<LocalDate> holidays) {
        public Calendar {
            if (zone == null || start == null || end == null || days == null || days.isEmpty()) {
                throw new IllegalArgumentException("A calendar needs a zone, working hours and at least one working day");
            }
            if (!end.isAfter(start)) throw new IllegalArgumentException("Work end must be after work start");
            holidays = holidays == null ? Set.of() : holidays;
        }

        public boolean isWorkingDay(LocalDate d) {
            return days.contains(d.getDayOfWeek()) && !holidays.contains(d);
        }

        /** Monday to Friday, 08:00 to 17:00, South African time, no holidays. */
        public static Calendar standard() {
            return new Calendar(ZoneId.of("Africa/Johannesburg"), LocalTime.of(8, 0), LocalTime.of(17, 0),
                    Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY), Set.of());
        }
    }

    /** The moment that is {@code seconds} of working time after {@code from}. Zero or less returns {@code from}. */
    public static Instant addWorkingSeconds(Instant from, long seconds, Calendar c) {
        if (seconds <= 0) return from;
        ZonedDateTime cur = from.atZone(c.zone());
        long remaining = seconds;
        for (int i = 0; i < MAX_DAYS; i++) {
            LocalDate date = cur.toLocalDate();
            if (c.isWorkingDay(date)) {
                ZonedDateTime ws = ZonedDateTime.of(date, c.start(), c.zone());
                ZonedDateTime we = ZonedDateTime.of(date, c.end(), c.zone());
                ZonedDateTime s = cur.isAfter(ws) ? cur : ws;
                if (s.isBefore(we)) {
                    long avail = Duration.between(s, we).getSeconds();
                    if (remaining <= avail) return s.plusSeconds(remaining).toInstant();
                    remaining -= avail;
                }
            }
            cur = ZonedDateTime.of(date.plusDays(1), LocalTime.MIDNIGHT, c.zone());
        }
        throw new IllegalStateException("No working time found within " + MAX_DAYS + " days");
    }

    /** Seconds of working time between the two moments (zero when {@code to} is not after {@code from}). */
    public static long workingSecondsBetween(Instant from, Instant to, Calendar c) {
        if (from == null || to == null || !to.isAfter(from)) return 0;
        ZonedDateTime a = from.atZone(c.zone());
        ZonedDateTime b = to.atZone(c.zone());
        long total = 0;
        for (LocalDate d = a.toLocalDate(); !d.isAfter(b.toLocalDate()); d = d.plusDays(1)) {
            if (!c.isWorkingDay(d)) continue;
            ZonedDateTime ws = ZonedDateTime.of(d, c.start(), c.zone());
            ZonedDateTime we = ZonedDateTime.of(d, c.end(), c.zone());
            ZonedDateTime s = a.isAfter(ws) ? a : ws;
            ZonedDateTime e = b.isBefore(we) ? b : we;
            if (e.isAfter(s)) total += Duration.between(s, e).getSeconds();
        }
        return total;
    }

    /** {@code from} plus {@code hours}, either as working time or plain elapsed time. */
    public static Instant addHours(Instant from, long hours, boolean businessHours, Calendar c) {
        return businessHours ? addWorkingSeconds(from, hours * 3600, c) : from.plusSeconds(hours * 3600);
    }
}
