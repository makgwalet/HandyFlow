package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.Set;

/** Rules for recording that an engagement file was assembled, and its retention date. The firm chooses the date; none is suggested. */
public final class FileAssemblyRules {
    private FileAssemblyRules() {}

    private static final Set<String> RECORDING_STATUSES = Set.of("COMPLETED", "ARCHIVED");
    private static final Set<String> ROLES = Set.of("PARTNER", "MANAGER");

    /** Planning labels from the IRBA rule on assembly and retention (confirm with the firm's technical partner): 60 calendar days, and at least five years from the report date. */
    public static final int ASSEMBLY_DAYS = 60;
    public static final int MINIMUM_RETENTION_YEARS = 5;

    /** NO_REPORT: no issued report yet. DUE: report issued, file not yet assembled, still inside the period. OVERDUE: not assembled and past it. ON_TIME and LATE: assembled within or after it. */
    public record Deadline(String status, LocalDate dueDate, Long daysLeft) {}

    public static LocalDate dueDate(LocalDate reportIssued) {
        return reportIssued == null ? null : reportIssued.plusDays(ASSEMBLY_DAYS);
    }

    public static Deadline deadline(LocalDate reportIssued, LocalDate assembledOn, LocalDate today) {
        if (reportIssued == null) return new Deadline("NO_REPORT", null, null);
        LocalDate due = dueDate(reportIssued);
        if (assembledOn != null) return new Deadline(assembledOn.isAfter(due) ? "LATE" : "ON_TIME", due, null);
        long left = java.time.temporal.ChronoUnit.DAYS.between(today, due);
        return new Deadline(left < 0 ? "OVERDUE" : "DUE", due, left);
    }

    /** A warning, never a block: other laws or the firm's own policy may require longer, and the firm decides. Null when fine or when there is no report date. */
    public static String retentionWarning(LocalDate reportIssued, LocalDate retentionUntil) {
        if (reportIssued == null || retentionUntil == null) return null;
        LocalDate minimum = reportIssued.plusYears(MINIMUM_RETENTION_YEARS);
        return retentionUntil.isBefore(minimum) ? "This date is earlier than " + minimum + ", five years after the report date. Check it against the IRBA rule and your own policy." : null;
    }

    public static String recordProblem(String engagementStatus, boolean alreadyRecorded, String teamRole, LocalDate assembledOn, LocalDate retentionUntil, String note, LocalDate today) {
        if (!RECORDING_STATUSES.contains(engagementStatus)) return "The file can be recorded as assembled only once the engagement is completed";
        if (alreadyRecorded) return "The file has already been recorded as assembled";
        if (teamRole == null || !ROLES.contains(teamRole)) return "Only a partner or manager on the engagement team can record this";
        if (assembledOn == null) return "Give the date the file was assembled";
        if (assembledOn.isAfter(today)) return "The assembly date cannot be in the future";
        if (retentionUntil == null) return "Give the date until which the file is kept";
        if (!retentionUntil.isAfter(assembledOn)) return "The retention date must be after the assembly date";
        if (note == null || note.isBlank()) return "Record what was assembled and where it is kept";
        return null;
    }

    public static String extendProblem(boolean recorded, String teamRole, LocalDate current, LocalDate newDate, String reason) {
        if (!recorded) return "The file has not been recorded as assembled";
        if (teamRole == null || !ROLES.contains(teamRole)) return "Only a partner or manager on the engagement team can extend retention";
        if (newDate == null || !newDate.isAfter(current)) return "The new retention date must be later than the current one";
        if (reason == null || reason.isBlank()) return "Say why retention is being extended";
        return null;
    }

    /** A change or addition after assembly: who made it, when, what and why, recorded by a partner or manager. The file itself stays locked; this is the record. */
    public static String changeProblem(boolean assembled, String teamRole, LocalDate assembledOn, LocalDate madeOn, String madeBy, String description, String reason, LocalDate today) {
        if (!assembled) return "The file has not been recorded as assembled";
        if (teamRole == null || !ROLES.contains(teamRole)) return "Only a partner or manager on the engagement team can record this";
        if (madeOn == null) return "Give the date the change was made";
        if (madeOn.isAfter(today)) return "The date cannot be in the future";
        if (madeOn.isBefore(assembledOn)) return "The change cannot be dated before the file was assembled";
        if (madeBy == null || madeBy.isBlank()) return "Say who made the change";
        if (madeBy.trim().length() > 200) return "The name can be at most 200 characters";
        if (description == null || description.isBlank()) return "Describe what was added or changed";
        if (reason == null || reason.isBlank()) return "Say why it was necessary";
        if (description.length() > 5000 || reason.length() > 5000) return "The text is too long (5 000 characters at most)";
        return null;
    }
}
