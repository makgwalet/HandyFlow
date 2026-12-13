package za.co.handyflow.platform.projects.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * Rules of the health and safety register, free of Spring so they are tested alone.
 * Whether an incident must be reported to the authorities is a legal question for the company's safety officer: the rules here only
 * suggest it and make sure a reportable incident is not closed before a report date is recorded.
 */
public final class SafetyRules {

    private SafetyRules() {}

    public static final Set<String> TYPES = Set.of("NEAR_MISS", "FIRST_AID", "MEDICAL", "LOST_TIME", "DAMAGE", "ENVIRONMENTAL", "FATALITY");

    public static String typeProblem(String type) {
        return type != null && TYPES.contains(type) ? null : "Choose the type of incident";
    }

    /** Serious injuries are suggested as reportable; the person recording it decides. */
    public static boolean reportableSuggested(String type, int daysLost) {
        return "FATALITY".equals(type) || "LOST_TIME".equals(type) || ("MEDICAL".equals(type) && daysLost > 0);
    }

    /** What is wrong with the fields of an incident, null when fine. */
    public static String fieldsProblem(String type, int daysLost, boolean injuredNeeded, String injuredName) {
        String t = typeProblem(type);
        if (t != null) return t;
        if (daysLost < 0) return "Days lost cannot be below zero";
        if (injuredNeeded && (injuredName == null || injuredName.isBlank())) return "Name the injured person";
        return null;
    }

    /** Types that involve an injured person. */
    public static boolean involvesPerson(String type) {
        return Set.of("FIRST_AID", "MEDICAL", "LOST_TIME", "FATALITY").contains(type);
    }

    /** Null when the incident can be closed: cause found, every corrective action done, and a reportable incident has its report date. */
    public static String closeProblem(String status, String rootCause, int openActions, boolean reportable, LocalDate reportedOn) {
        if ("CLOSED".equals(status)) return "This incident is already closed";
        if (rootCause == null || rootCause.isBlank()) return "Record the root cause before closing";
        if (openActions > 0) return openActions + " corrective action" + (openActions == 1 ? " is" : "s are") + " not done yet";
        if (reportable && reportedOn == null) return "This incident is marked reportable: record the date it was reported";
        return null;
    }

    /** Whole days since the last lost-time injury or fatality, or null when there has never been one. */
    public static Integer daysSinceLostTime(List<LostTime> incidents, LocalDate today) {
        LocalDate last = null;
        for (LostTime i : incidents) {
            if (!("LOST_TIME".equals(i.type()) || "FATALITY".equals(i.type()))) continue;
            if (i.date().isAfter(today)) continue;
            if (last == null || i.date().isAfter(last)) last = i.date();
        }
        return last == null ? null : (int) ChronoUnit.DAYS.between(last, today);
    }

    public record LostTime(String type, LocalDate date) {}

    /** Attendee names, one per line or comma separated, counted without blanks or repeats. */
    public static List<String> attendeeNames(String text) {
        if (text == null) return List.of();
        return java.util.Arrays.stream(text.split("[\\r\\n,;]+")).map(String::trim).filter(s -> !s.isEmpty())
                .map(s -> s.replaceAll("\\s+", " ")).distinct().toList();
    }
}
