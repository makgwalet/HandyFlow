package za.co.handyflow.platform.collectionsagency.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Pure rules for watching debts that may be time-barred. The period is a setting, not a legal statement. */
public final class CollAgencyPrescriptionRules {

    private CollAgencyPrescriptionRules() {}

    public record Settings(boolean enabled, int years, int warnDays, boolean paymentsInterrupt, String sourceNote, boolean verifiedByCounsel) {}

    /** band: EXPIRED, EXPIRING (within warnDays), OK, or UNKNOWN (no date to count from). */
    public record Assessment(LocalDate countingFrom, LocalDate expiryDate, Long daysLeft, String band) {}

    public static Settings defaults() { return new Settings(false, 3, 90, false, null, false); }

    public static String settingsProblem(Settings s) {
        if (s.years() < 1 || s.years() > 30) return "The number of years must be between 1 and 30.";
        if (s.warnDays() < 0 || s.warnDays() > 730) return "The warning period must be between 0 and 730 days.";
        if (s.enabled() && (s.sourceNote() == null || s.sourceNote().isBlank())) return "Say where the period comes from before switching the watch on.";
        return null;
    }

    /** Why an interruption cannot be recorded, or null. */
    public static String eventProblem(LocalDate eventDate, String note, LocalDate today) {
        if (eventDate == null) return "Enter the date.";
        if (eventDate.isAfter(today)) return "The date cannot be in the future.";
        if (note == null || note.isBlank()) return "Write down what happened, for example the debtor acknowledged the debt in writing.";
        return null;
    }

    /** The latest of the dates that start or restart the clock, or null when there is none. */
    public static LocalDate countingFrom(Settings s, LocalDate originalDebtDate, LocalDate lastReceiptDate, LocalDate lastEventDate) {
        LocalDate best = originalDebtDate;
        if (lastEventDate != null && (best == null || lastEventDate.isAfter(best))) best = lastEventDate;
        if (s.paymentsInterrupt() && lastReceiptDate != null && (best == null || lastReceiptDate.isAfter(best))) best = lastReceiptDate;
        return best;
    }

    public static Assessment assess(Settings s, LocalDate originalDebtDate, LocalDate lastReceiptDate, LocalDate lastEventDate, LocalDate today) {
        LocalDate from = countingFrom(s, originalDebtDate, lastReceiptDate, lastEventDate);
        if (from == null) return new Assessment(null, null, null, "UNKNOWN");
        LocalDate expiry = from.plusYears(s.years());
        long left = ChronoUnit.DAYS.between(today, expiry);
        String band = left < 0 ? "EXPIRED" : left <= s.warnDays() ? "EXPIRING" : "OK";
        return new Assessment(from, expiry, left, band);
    }
}
