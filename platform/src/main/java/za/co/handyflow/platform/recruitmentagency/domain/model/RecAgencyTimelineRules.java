package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/** Puts what happened to a candidate, from every part of the module, into one list with the latest first. */
public final class RecAgencyTimelineRules {
    private RecAgencyTimelineRules() {}

    public static final int DEFAULT_LIMIT = 300;
    public static final int MAX_DETAIL = 300;

    /** {@code kind} says where it came from: CANDIDATE, APPLICATION, PLACEMENT, INTERVIEW, ASSESSMENT, MESSAGE or FEEDBACK. */
    public record Event(Instant at, String kind, String title, String detail, String roleTitle) {}

    /** Newest first; events with no time are left out, ties keep a steady order so the screen does not jump about. */
    public static List<Event> merge(List<Event> events, int limit) {
        int cap = limit <= 0 ? DEFAULT_LIMIT : limit;
        return events.stream()
                .filter(e -> e != null && e.at() != null)
                .sorted(Comparator.comparing(Event::at).reversed()
                        .thenComparing(Event::kind)
                        .thenComparing(Event::title))
                .limit(cap)
                .toList();
    }

    /** Long free text is shortened so one chatty note cannot crowd the timeline. */
    public static String brief(String text) {
        if (text == null) return null;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) return null;
        return t.length() <= MAX_DETAIL ? t : t.substring(0, MAX_DETAIL - 1) + "…";
    }

    public static String stage(String s) {
        return s == null ? "" : s.toLowerCase().replace('_', ' ');
    }
}
