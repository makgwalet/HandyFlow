package za.co.handyflow.platform.accountant.application.internal;

import java.util.Set;

/**
 * Which payment reminder (7, 30 or 60 days overdue) a fee note is owed. Catch-up like {@link ReminderRules}: a missed
 * day still sends the right one, a longer stage is never followed by a shorter one, and nothing is sent after 120 days
 * (by then it is a phone call, not an email).
 */
public final class DunningRules {
    private DunningRules() {}

    public static final int MAX_DAYS = 120;

    /** The stage to send now (7, 30 or 60), or 0 for nothing. {@code sent} holds the stages already sent. */
    public static int stage(long daysOverdue, Set<Integer> sent) {
        if (daysOverdue < 7 || daysOverdue > MAX_DAYS) return 0;
        int due = daysOverdue >= 60 ? 60 : daysOverdue >= 30 ? 30 : 7;
        for (int s : sent) if (s >= due) return 0;
        return due;
    }
}
