package za.co.handyflow.platform.fleet.application.internal;

/**
 * When to remind about a document that expires. The daily sweeps hold no "already sent" record, so the rule is by the number of days left:
 * early warnings at 60, 30, 14, 7, 3 and 1 days, on the day itself, and then once a week while it stays expired (7, 14, 21 ... days overdue).
 * An expired disc, licence or warranty is never silent, and a missed run loses at most one reminder.
 */
public final class ComplianceAlertRules {
    private ComplianceAlertRules() {}

    private static final int[] WARNING_DAYS = {60, 30, 14, 7, 3, 1};

    /** True if a reminder is due today. {@code daysUntil} is negative once the date has passed. */
    public static boolean alertToday(long daysUntil) {
        if (daysUntil == 0) return true;
        if (daysUntil < 0) return (-daysUntil) % 7 == 0;
        for (int d : WARNING_DAYS) if (daysUntil == d) return true;
        return false;
    }

    /** "expires in 7 days", "expires today", "expired 14 days ago". */
    public static String when(long daysUntil) {
        if (daysUntil == 0) return "expires today";
        if (daysUntil == 1) return "expires tomorrow";
        if (daysUntil > 0) return "expires in " + daysUntil + " days";
        long over = -daysUntil;
        return "expired " + over + (over == 1 ? " day ago" : " days ago");
    }

    /** "expiring in 7 days" for a heading, "EXPIRED 14 days ago" once past. */
    public static String headline(long daysUntil) {
        if (daysUntil == 0) return "expires today";
        if (daysUntil == 1) return "expires tomorrow";
        if (daysUntil > 0) return "expiring in " + daysUntil + " days";
        return "EXPIRED " + (-daysUntil) + (daysUntil == -1 ? " day ago" : " days ago");
    }
}
