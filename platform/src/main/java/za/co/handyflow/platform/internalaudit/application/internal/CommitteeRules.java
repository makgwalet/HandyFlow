package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.LocalDate;

/** Rules for committee meetings, packs and decisions (V1142). Pure logic. */
public final class CommitteeRules {
    private CommitteeRules() {}
    public static final String INVALID_CODE = "INVALID_COMMITTEE";
    public static final String STATE_CODE = "COMMITTEE_STATE";
    public static final int MIN_TEXT = 10;

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    public static String meetingProblem(String title, LocalDate date, String agenda) {
        if (blank(title) || title.trim().length() > 200) return "Give a title of up to 200 characters.";
        if (date == null) return "Give the meeting date.";
        if (agenda != null && agenda.length() > 2000) return "The agenda can be up to 2000 characters.";
        return null;
    }

    /** Only a planned meeting can be edited or have its pack changed. */
    public static String plannedOnly(String status) {
        return "PLANNED".equals(status) ? null : "Only a planned meeting can be changed.";
    }

    /** Only issued reports go in a pack. */
    public static String packProblem(String meetingStatus, String reportStatus) {
        String p = plannedOnly(meetingStatus);
        if (p != null) return p;
        return "ISSUED".equals(reportStatus) ? null : "Only an issued report can be put in a pack.";
    }

    /** Null when the meeting can move from one status to the other. */
    public static String moveProblem(String from, String to) {
        if (!"PLANNED".equals(from)) return "This meeting is already " + from.toLowerCase() + ".";
        return "HELD".equals(to) || "CANCELLED".equals(to) ? null : "A planned meeting can be held or cancelled.";
    }

    /** Decisions are recorded once the meeting has been held. */
    public static String decisionProblem(String meetingStatus, String text, String owner) {
        if (!"HELD".equals(meetingStatus)) return "Decisions are recorded after the meeting is marked as held.";
        int n = text == null ? 0 : text.trim().length();
        if (n < MIN_TEXT || n > 1000) return "Describe the decision in " + MIN_TEXT + " to 1000 characters.";
        if (owner != null && owner.length() > 100) return "The owner can be up to 100 characters.";
        return null;
    }

    public static String doneProblem(String currentStatus, String note) {
        if (!"OPEN".equals(currentStatus)) return "This decision is already done.";
        int n = note == null ? 0 : note.trim().length();
        return n < MIN_TEXT || n > 500 ? "Say how it was done in " + MIN_TEXT + " to 500 characters." : null;
    }

    /** A decision is overdue when it is open and its due date has passed. */
    public static boolean overdue(String status, LocalDate due, LocalDate today) {
        return "OPEN".equals(status) && due != null && due.isBefore(today);
    }

    public static final int REMINDER_LEAD_DAYS = 3;

    /** A planned meeting is reminded once, from three days before its date until the day itself. */
    public static boolean dueForReminder(String status, boolean alreadyReminded, LocalDate meetingDate, LocalDate today) {
        if (!"PLANNED".equals(status) || alreadyReminded || meetingDate == null) return false;
        long days = java.time.temporal.ChronoUnit.DAYS.between(today, meetingDate);
        return days >= 0 && days <= REMINDER_LEAD_DAYS;
    }
}
