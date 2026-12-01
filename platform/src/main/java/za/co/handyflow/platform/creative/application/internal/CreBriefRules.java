package za.co.handyflow.platform.creative.application.internal;

import java.util.ArrayList;
import java.util.List;

/** When a structured brief is complete enough to start work from. Pure. A brief is complete when it says what the work is for, who it is for, and what is to be delivered. */
public final class CreBriefRules {

    private CreBriefRules() {}

    /** The names of the required fields that are empty, in the order the form shows them. Empty list means the brief is complete. */
    public static List<String> missing(String objectives, String targetAudience, String deliverables) {
        List<String> m = new ArrayList<>();
        if (blank(objectives)) m.add("objectives");
        if (blank(targetAudience)) m.add("targetAudience");
        if (blank(deliverables)) m.add("deliverables");
        return m;
    }

    /** Empty or whitespace-only becomes null, so a cleared field is stored as empty. */
    public static String clean(String s) { return blank(s) ? null : s.trim(); }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
