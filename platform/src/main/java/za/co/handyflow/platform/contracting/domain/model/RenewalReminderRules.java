package za.co.handyflow.platform.contracting.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * When the people looking after a contract are reminded that it ends. The first reminder is at the contract's own notice period
 * (renewalNoticeDays: 30, 60, 90 ...), then 14, 7 and 1 days before, for those that fall inside the notice period. The four "sent"
 * markers on the contract are keyed 30 (the first reminder, whatever its length), 14, 7 and 1.
 */
public final class RenewalReminderRules {
    private RenewalReminderRules() {}

    public static final int MAX_NOTICE_DAYS = 365;
    private static final int[] LATER = {14, 7, 1};

    /** The days-before-end at which reminders fire for this notice period, largest first. */
    public static List<Integer> thresholds(int noticeDays) {
        int first = Math.max(1, Math.min(noticeDays, MAX_NOTICE_DAYS));
        List<Integer> t = new ArrayList<>();
        t.add(first);
        for (int d : LATER) if (d < first) t.add(d);
        return t;
    }

    /** The marker a threshold is stored under: the first reminder is always "30". */
    public static int markerFor(int noticeDays, int threshold) {
        return threshold == thresholds(noticeDays).get(0) ? 30 : threshold;
    }

    /** A reminder is due when some threshold at or beyond the days left has not been sent. */
    public static boolean due(long daysUntilEnd, int noticeDays, IntPredicate markerSent) {
        if (daysUntilEnd < 0) return false;
        for (int t : thresholds(noticeDays)) if (daysUntilEnd <= t && !markerSent.test(markerFor(noticeDays, t))) return true;
        return false;
    }

    /** After a reminder goes out, every threshold already reached counts as sent, so a late contract gets one reminder, not four in a row. */
    public static List<Integer> markersToSet(long daysUntilEnd, int noticeDays) {
        List<Integer> out = new ArrayList<>();
        for (int t : thresholds(noticeDays)) if (daysUntilEnd <= t) out.add(markerFor(noticeDays, t));
        return out;
    }
}
