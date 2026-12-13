package za.co.handyflow.platform.projects.application.internal;

import java.time.LocalDate;
import java.time.DayOfWeek;
import java.util.*;

/** Builds the weekly safety reminder: what is listed, how it is worded, and when it is sent. Pure, so it can be tested without Spring. */
public final class SafetyReminderRules {
    private SafetyReminderRules() {}

    /** At most this many lines go into one email; the rest are counted. */
    public static final int MAX_LINES = 15;

    /** The reminder goes out on Mondays only, so it is a weekly nudge and not daily noise. */
    public static boolean isSendDay(LocalDate today) { return today.getDayOfWeek() == DayOfWeek.MONDAY; }

    public static String inductionLine(String person, LocalDate validUntil, LocalDate today) {
        return validUntil.isBefore(today) ? person + ": induction expired " + validUntil : person + ": induction runs out " + validUntil;
    }

    public static String permitLine(int number, String holder, LocalDate validUntil) {
        return String.format("PTW-%03d (%s): still issued, ended %s", number, holder, validUntil);
    }

    /** Groups lines by tenant and project, keeping the order given. Key is "tenantId|projectName". */
    public static Map<String, List<String>> group(List<String[]> rows) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String[] r : rows) out.computeIfAbsent(r[0] + "|" + r[1], k -> new ArrayList<>()).add(r[2]);
        return out;
    }

    /** The lines to show, with a last line saying how many were left out. */
    public static List<String> clip(List<String> lines) {
        if (lines.size() <= MAX_LINES) return lines;
        List<String> out = new ArrayList<>(lines.subList(0, MAX_LINES));
        out.add("and " + (lines.size() - MAX_LINES) + " more: open the Safety tab to see them all");
        return out;
    }
}
