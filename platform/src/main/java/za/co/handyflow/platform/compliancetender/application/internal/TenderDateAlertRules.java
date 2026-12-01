package za.co.handyflow.platform.compliancetender.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * When to warn about a tender's dates. The check runs once a day and keeps no record of what it has sent, so a warning is raised only on the exact days
 * below; that way nobody is told twice and nothing needs storing.
 * <ul>
 *   <li>Closing: 7, 3, 1 and 0 days before; and once, the day after, when a closing date has passed and the tender is still not submitted.</li>
 *   <li>Briefing and site inspection: 3, 1 and 0 days before. A missed briefing is not chased: the closing warnings cover the outcome.</li>
 * </ul>
 */
public final class TenderDateAlertRules {

    private TenderDateAlertRules() {}

    static final Set<Long> CLOSING_DAYS = Set.of(7L, 3L, 1L, 0L);
    static final Set<Long> MEETING_DAYS = Set.of(3L, 1L, 0L);
    static final long MISSED_CLOSING_DAY = -1L;

    public enum Kind { CLOSING, BRIEFING, SITE_INSPECTION }

    public record Alert(Kind kind, LocalDate date, long daysLeft) {
        /** Critical on the day itself and after a missed closing. */
        public boolean critical() { return daysLeft <= 0; }

        public String describe(String tenderLabel) {
            String what = switch (kind) {
                case CLOSING -> "closes";
                case BRIEFING -> "has its briefing";
                case SITE_INSPECTION -> "has its site inspection";
            };
            if (daysLeft == MISSED_CLOSING_DAY) return tenderLabel + " closed yesterday (" + date + ") and was not submitted";
            if (daysLeft == 0) return tenderLabel + " " + what + " TODAY (" + date + ")";
            if (daysLeft == 1) return tenderLabel + " " + what + " tomorrow (" + date + ")";
            return tenderLabel + " " + what + " in " + daysLeft + " days (" + date + ")";
        }
    }

    /** The alerts to raise today for one tender that is still being prepared. Dates may be null. */
    public static List<Alert> alerts(LocalDate today, LocalDate closing, LocalDate briefing, LocalDate siteInspection) {
        List<Alert> out = new ArrayList<>();
        if (closing != null) {
            long d = ChronoUnit.DAYS.between(today, closing);
            if (CLOSING_DAYS.contains(d) || d == MISSED_CLOSING_DAY) out.add(new Alert(Kind.CLOSING, closing, d));
        }
        if (briefing != null) {
            long d = ChronoUnit.DAYS.between(today, briefing);
            if (MEETING_DAYS.contains(d)) out.add(new Alert(Kind.BRIEFING, briefing, d));
        }
        if (siteInspection != null) {
            long d = ChronoUnit.DAYS.between(today, siteInspection);
            if (MEETING_DAYS.contains(d)) out.add(new Alert(Kind.SITE_INSPECTION, siteInspection, d));
        }
        return out;
    }
}
