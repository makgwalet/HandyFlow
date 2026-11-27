package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** When a client is reminded. Each reminder is sent once per item per threshold, so a late first look never sends a burst. */
public final class NotificationRules {
    private NotificationRules() {}

    public static final int[] DEADLINE_DAYS = {7, 3, 1};
    public static final int[] INPUT_DAYS = {3, 1};

    public static final String RUN_AWAITING = "RUN_AWAITING", RUN_FINALISED = "RUN_FINALISED", INPUTS_DUE = "INPUTS_DUE", DEADLINE_NEAR = "DEADLINE_NEAR";

    /**
     * The reminder threshold that applies today, or null when it is too early, or the date has passed.
     * The smallest threshold that is still at or above the days left: with 5 days left and thresholds 7, 3, 1 it is 7.
     */
    public static Integer threshold(LocalDate today, LocalDate due, int[] thresholds) {
        if (today == null || due == null) return null;
        long left = ChronoUnit.DAYS.between(today, due);
        if (left < 0) return null;
        Integer best = null;
        for (int t : thresholds) if (left <= t && (best == null || t < best)) best = t;
        return best;
    }

    /** What makes a send unique: the item and the threshold. Two sends with the same key to the same person are one. */
    public static String key(String item, Integer threshold) {
        return threshold == null ? item : item + ":" + threshold;
    }

    public static String dayWords(long days) {
        return days <= 0 ? "today" : days == 1 ? "tomorrow" : "in " + days + " days";
    }
}
