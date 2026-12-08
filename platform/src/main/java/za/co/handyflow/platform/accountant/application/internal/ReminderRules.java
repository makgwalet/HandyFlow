package za.co.handyflow.platform.accountant.application.internal;

/**
 * Which reminder (30, 7 or 1 day) is owed for an item due in {@code daysLeft} days.
 * Works as a catch-up: if the job missed a day, the next run still sends the right one,
 * and never sends a longer window after a shorter one.
 */
public final class ReminderRules {

    private ReminderRules() {}

    /** @param window 30, 7 or 1; 0 means nothing to send. Flags to set after sending. */
    public record Decision(int window, boolean mark30, boolean mark7, boolean mark1) {
        public boolean send() { return window > 0; }
    }

    private static final Decision NONE = new Decision(0, false, false, false);

    public static Decision decide(long daysLeft, boolean sent30, boolean sent7, boolean sent1) {
        if (daysLeft < 0 || daysLeft > 30) return NONE;
        if (daysLeft <= 1) return sent1 ? NONE : new Decision(1, true, true, true);
        if (daysLeft <= 7) return sent7 ? NONE : new Decision(7, true, true, false);
        return sent30 ? NONE : new Decision(30, true, false, false);
    }

    /** Clients in these stages get no reminders, overdue flips or recurring runs. */
    public static boolean quietStage(String stage) {
        return "PAUSED".equals(stage) || "OFFBOARDING".equals(stage) || "CLOSED".equals(stage);
    }
}
