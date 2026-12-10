package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * Rules for the register of suspected reportable irregularities and non-compliance with laws and regulations.
 * The firm decides what is reportable; nothing here says whether a matter is. The 3 and 30 day periods are planning labels from
 * section 45 of the Auditing Profession Act, to be confirmed by the firm's technical partner. Pure, so tested without Spring.
 */
public final class IrregularityRules {
    private IrregularityRules() {}

    public static final String RI = "REPORTABLE_IRREGULARITY";
    public static final String NOCLAR = "NOCLAR";
    public static final Set<String> CATEGORIES = Set.of(RI, NOCLAR);
    public static final Set<String> OUTCOMES = Set.of("NO_IRREGULARITY", "RESOLVED", "CONTINUING");
    private static final Set<String> ROLES = Set.of("PARTNER", "MANAGER");

    public static final int BOARD_NOTICE_DAYS = 3;
    public static final int SECOND_REPORT_DAYS = 30;

    /** DONE_ON_TIME, DONE_LATE, DUE, OVERDUE, or NOT_STARTED when the first report has not been sent. */
    public record Item(String status, LocalDate dueDate, Long daysLeft) {}
    public record Tracker(Item boardNotice, Item secondReport) {}

    public static String createProblem(String category, String description, LocalDate identifiedOn, LocalDate today) {
        if (category == null || !CATEGORIES.contains(category)) return "Choose reportable irregularity or non-compliance with laws and regulations";
        if (description == null || description.isBlank()) return "Describe what was identified";
        if (description.length() > 5000) return "The description is too long (5 000 characters at most)";
        if (identifiedOn == null) return "Give the date it was identified";
        if (identifiedOn.isAfter(today)) return "The date identified cannot be in the future";
        return null;
    }

    private static String roleProblem(String teamRole) {
        return teamRole != null && ROLES.contains(teamRole) ? null : "Only a partner or manager on the engagement team can record this";
    }

    /** Close a matter as not reportable (irregularity) or as dealt with (non-compliance), with the reasoning. */
    public static String concludeProblem(String category, String status, String teamRole, String note) {
        if (!"ASSESSING".equals(status)) return "Only a matter still being assessed can be concluded this way";
        String p = roleProblem(teamRole);
        if (p != null) return p;
        if (note == null || note.isBlank()) return RI.equals(category) ? "Record why it is not treated as reportable" : "Record how it was dealt with";
        if (note.length() > 5000) return "The note is too long (5 000 characters at most)";
        return null;
    }

    public static String firstReportProblem(String category, String status, String teamRole, LocalDate sentOn, LocalDate identifiedOn, LocalDate today) {
        if (!RI.equals(category)) return "Reports to the regulator are recorded for reportable irregularities only";
        if (!"ASSESSING".equals(status)) return "The first report can be recorded only while the matter is being assessed";
        String p = roleProblem(teamRole);
        if (p != null) return p;
        if (sentOn == null) return "Give the date the report was sent";
        if (sentOn.isAfter(today)) return "The date sent cannot be in the future";
        if (sentOn.isBefore(identifiedOn)) return "The report cannot be sent before the matter was identified";
        return null;
    }

    public static String boardNoticeProblem(String status, LocalDate firstSentOn, LocalDate alreadyNotified, String teamRole, LocalDate sentOn, LocalDate today) {
        if (!"REPORTED".equals(status) || firstSentOn == null) return "Record the first report before the notice to the board";
        if (alreadyNotified != null) return "The notice to the board is already recorded";
        String p = roleProblem(teamRole);
        if (p != null) return p;
        if (sentOn == null) return "Give the date the board was notified";
        if (sentOn.isAfter(today)) return "The date cannot be in the future";
        if (sentOn.isBefore(firstSentOn)) return "The notice cannot be earlier than the first report";
        return null;
    }

    public static String secondReportProblem(String status, LocalDate firstSentOn, String teamRole, LocalDate sentOn, String outcome, String note, LocalDate today) {
        if (!"REPORTED".equals(status) || firstSentOn == null) return "Record the first report before the second";
        String p = roleProblem(teamRole);
        if (p != null) return p;
        if (sentOn == null) return "Give the date the second report was sent";
        if (sentOn.isAfter(today)) return "The date cannot be in the future";
        if (sentOn.isBefore(firstSentOn)) return "The second report cannot be earlier than the first";
        if (outcome == null || !OUTCOMES.contains(outcome)) return "Choose the outcome stated in the second report";
        if (note != null && note.length() > 5000) return "The note is too long (5 000 characters at most)";
        return null;
    }

    private static Item item(LocalDate start, int days, LocalDate doneOn, LocalDate today) {
        LocalDate due = start.plusDays(days);
        if (doneOn != null) return new Item(doneOn.isAfter(due) ? "DONE_LATE" : "DONE_ON_TIME", due, null);
        long left = ChronoUnit.DAYS.between(today, due);
        return new Item(left < 0 ? "OVERDUE" : "DUE", due, left);
    }

    /** Dates counted from the day the first report was sent. Before that, nothing is running. */
    public static Tracker tracker(LocalDate firstSentOn, LocalDate boardNotifiedOn, LocalDate secondSentOn, LocalDate today) {
        if (firstSentOn == null) return new Tracker(new Item("NOT_STARTED", null, null), new Item("NOT_STARTED", null, null));
        return new Tracker(item(firstSentOn, BOARD_NOTICE_DAYS, boardNotifiedOn, today), item(firstSentOn, SECOND_REPORT_DAYS, secondSentOn, today));
    }

    /** Anything overdue, for the firm-wide list. */
    public static boolean needsAttention(Tracker t) {
        return "OVERDUE".equals(t.boardNotice().status()) || "OVERDUE".equals(t.secondReport().status());
    }
}
