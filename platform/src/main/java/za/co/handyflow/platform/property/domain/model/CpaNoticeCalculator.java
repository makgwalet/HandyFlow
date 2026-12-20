package za.co.handyflow.platform.property.domain.model;

import java.time.LocalDate;

/**
 * The Consumer Protection Act s14 dates for a fixed-term residential lease (R-CPA-01, 05, 06):
 * <ul>
 *   <li>The landlord's expiry notice must be given not more than 80 and not less than 40 business days before the end date.</li>
 *   <li>The tenant may cancel on 20 business days' written notice.</li>
 *   <li>Before cancelling for breach the landlord gives 20 business days to remedy.</li>
 * </ul>
 * Business days are counted after the day the notice is given, up to and including the end date. Product rules, not legal advice.
 */
public final class CpaNoticeCalculator {
    private CpaNoticeCalculator() {}

    public static final int EXPIRY_MAX_BUSINESS_DAYS = 80;
    public static final int EXPIRY_MIN_BUSINESS_DAYS = 40;
    public static final int CANCELLATION_BUSINESS_DAYS = 20;
    public static final int REMEDY_BUSINESS_DAYS = 20;

    /** The first and last calendar day on which the expiry notice may be given. */
    public record Window(LocalDate earliest, LocalDate latest) {
        public boolean contains(LocalDate d) { return !d.isBefore(earliest) && !d.isAfter(latest); }
    }

    public enum Timing { TOO_EARLY, IN_WINDOW, TOO_LATE }

    public static Window expiryWindow(LocalDate endDate, SaCalendar cal) {
        // count(X) = business days in (X, end]. Earliest X with count <= 80 is the 81st business day back; latest X with count >= 40 is the day before the 40th.
        LocalDate earliest = cal.nthBusinessDayBack(endDate, EXPIRY_MAX_BUSINESS_DAYS + 1);
        LocalDate latest = cal.nthBusinessDayBack(endDate, EXPIRY_MIN_BUSINESS_DAYS).minusDays(1);
        return new Window(earliest, latest);
    }

    public static Timing timing(LocalDate noticeDate, LocalDate endDate, SaCalendar cal) {
        int days = cal.between(noticeDate, endDate);
        if (days > EXPIRY_MAX_BUSINESS_DAYS) return Timing.TOO_EARLY;
        if (days < EXPIRY_MIN_BUSINESS_DAYS) return Timing.TOO_LATE;
        return Timing.IN_WINDOW;
    }

    /** The day a lease ends when the tenant gives written notice on {@code noticeDate}. */
    public static LocalDate tenantCancellationDate(LocalDate noticeDate, SaCalendar cal) {
        return cal.plus(noticeDate, CANCELLATION_BUSINESS_DAYS);
    }

    /** The day the tenant's time to remedy a breach runs out; cancelling for breach is refused before it. */
    public static LocalDate remedyDeadline(LocalDate breachNoticeDate, SaCalendar cal) {
        return cal.plus(breachNoticeDate, REMEDY_BUSINESS_DAYS);
    }

    /** Business days left to give the expiry notice, counting to the end of the window; zero or negative once it has closed. */
    public static int businessDaysLeftInWindow(LocalDate today, LocalDate endDate, SaCalendar cal) {
        Window w = expiryWindow(endDate, cal);
        return today.isAfter(w.latest()) ? -cal.between(w.latest(), today) : cal.between(today.minusDays(1), w.latest());
    }
}
