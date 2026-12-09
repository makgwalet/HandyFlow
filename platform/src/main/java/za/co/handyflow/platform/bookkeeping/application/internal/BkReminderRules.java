package za.co.handyflow.platform.bookkeeping.application.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * When a client is reminded about a request still open, and what the reminder says. Pure. A request is reminded once it has been open for the set number of
 * days, then again after that many more days since the last reminder, and never more than {@link #MAX_REMINDERS} times: after that the practice follows up
 * itself.
 */
public final class BkReminderRules {
    private BkReminderRules() {}

    public static final int DEFAULT_AFTER_DAYS = 7;
    public static final int MIN_DAYS = 2;
    public static final int MAX_DAYS = 60;
    public static final int MAX_REMINDERS = 3;
    public static final int LISTED = 5;
    public static final int LISTED_LENGTH = 100;

    public static String daysProblem(int days) {
        return days < MIN_DAYS || days > MAX_DAYS ? "Use a number of days from " + MIN_DAYS + " to " + MAX_DAYS + "." : null;
    }

    public static boolean due(String status, Instant askedAt, Instant lastRemindedAt, int remindersSent, Instant now, int afterDays) {
        if (!"OPEN".equals(status) || askedAt == null || now == null) return false;
        if (remindersSent >= MAX_REMINDERS) return false;
        Instant from = lastRemindedAt != null ? lastRemindedAt : askedAt;
        return !now.isBefore(from.plus(Duration.ofDays(afterDays)));
    }

    public static String title(int count) {
        return count == 1 ? "Your bookkeeper is waiting for 1 thing from you" : "Your bookkeeper is waiting for " + count + " things from you";
    }

    /** The reminder text: the first few requests, then a count of the rest. Plain wording, no pressure and no claim about consequences. */
    public static String message(List<String> questions) {
        StringBuilder sb = new StringBuilder("Your bookkeeper still needs an answer or a document for:\n");
        int shown = Math.min(LISTED, questions.size());
        for (int i = 0; i < shown; i++) sb.append("- ").append(shorten(questions.get(i))).append('\n');
        if (questions.size() > shown) sb.append("and ").append(questions.size() - shown).append(" more.\n");
        sb.append("Please log in to your portal to reply or send the file. If you have already sent it another way, tell us there so we can close the request.");
        return sb.toString();
    }

    static String shorten(String s) {
        String t = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        return t.length() <= LISTED_LENGTH ? t : t.substring(0, LISTED_LENGTH - 1).trim() + "…";
    }
}
