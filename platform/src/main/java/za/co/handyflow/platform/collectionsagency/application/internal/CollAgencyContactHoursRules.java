package za.co.handyflow.platform.collectionsagency.application.internal;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Pure contact-hours rule. Contact is allowed from the earliest hour up to and including the latest hour on the dot, and on Sundays only if allowed. */
public final class CollAgencyContactHoursRules {

    private CollAgencyContactHoursRules() {}

    public record Settings(boolean enabled, int earliestHour, int latestHour, boolean allowSunday, String zone,
                           String sourceNote, boolean verifiedByCounsel) {}

    public record Check(boolean allowed, String reason) {}

    public static Settings defaults() {
        return new Settings(false, 6, 21, false, "Africa/Johannesburg", null, false);
    }

    /** Why the settings cannot be saved, or null. */
    public static String settingsProblem(Settings s) {
        if (s.earliestHour() < 0 || s.earliestHour() > 23) return "The earliest hour must be between 0 and 23.";
        if (s.latestHour() < 1 || s.latestHour() > 24) return "The latest hour must be between 1 and 24.";
        if (s.earliestHour() >= s.latestHour()) return "The earliest hour must be before the latest hour.";
        try {
            ZoneId.of(s.zone());
        } catch (Exception e) {
            return "\"" + s.zone() + "\" is not a known time zone.";
        }
        return null;
    }

    public static Check check(Settings s, Instant at) {
        if (!s.enabled()) return new Check(true, "The contact-hours rule is not switched on.");
        ZonedDateTime local = at.atZone(ZoneId.of(s.zone()));
        return checkLocal(s, local.toLocalDate(), local.toLocalTime());
    }

    /** Judge a contact by its local date and time of day in the rule's zone (as logged by staff). */
    public static Check checkLocal(Settings s, LocalDate date, LocalTime t) {
        if (!s.enabled()) return new Check(true, "The contact-hours rule is not switched on.");
        if (!s.allowSunday() && date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return new Check(false, "Contact is not permitted on Sundays.");
        }
        LocalTime earliest = LocalTime.of(s.earliestHour(), 0);
        LocalTime latest = s.latestHour() == 24 ? LocalTime.MAX : LocalTime.of(s.latestHour(), 0);
        if (t.isBefore(earliest)) return new Check(false, "Too early: contact is not permitted before " + earliest + ".");
        if (t.isAfter(latest)) return new Check(false, "Too late: contact is not permitted after " + (s.latestHour() == 24 ? "midnight" : latest.toString()) + ".");
        return new Check(true, "Within permitted contact hours.");
    }
}
