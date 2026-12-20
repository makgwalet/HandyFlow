package za.co.handyflow.platform.property.domain.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Which arrears reminder a charge is due for (R-ARR-05). Steps are days late, for example 3, 10, 21. Only the most advanced step that is
 * due is sent, and never one at or below a step already sent, so switching reminders on does not send three emails in one day.
 */
public final class ReminderPlan {
    private ReminderPlan() {}

    public static final List<Integer> DEFAULT_STEPS = List.of(3, 10, 21);

    /** "3, 10,21" gives [3,10,21]. Bad or non-positive entries are dropped; empty falls back to the default. Sorted, no duplicates, at most 6. */
    public static List<Integer> parse(String text) {
        List<Integer> out = new ArrayList<>();
        if (text != null) for (String p : text.split("[,; ]+")) {
            try {
                int n = Integer.parseInt(p.trim());
                if (n > 0 && n <= 365 && !out.contains(n)) out.add(n);
            } catch (NumberFormatException ignored) { /* skip */ }
        }
        if (out.isEmpty()) return DEFAULT_STEPS;
        out.sort(null);
        return out.size() > 6 ? List.copyOf(out.subList(0, 6)) : List.copyOf(out);
    }

    /** The 1-based step to send now, or 0 for none. lastSent is the highest step already sent for this charge (0 if none). */
    public static int stepDue(long daysLate, List<Integer> steps, int lastSent) {
        int due = 0;
        for (int i = 0; i < steps.size(); i++) if (daysLate >= steps.get(i)) due = i + 1;
        return due > lastSent ? due : 0;
    }

    /** firm tone from the second step on; final on the last when there are three or more steps. */
    public static String tone(int step, int stepCount) {
        if (step >= stepCount && stepCount >= 3) return "FINAL";
        return step >= 2 ? "FIRM" : "FRIENDLY";
    }
}
