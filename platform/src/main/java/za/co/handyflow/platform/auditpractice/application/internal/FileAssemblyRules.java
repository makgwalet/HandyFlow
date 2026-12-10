package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.Set;

/** Rules for recording that an engagement file was assembled, and its retention date. The firm chooses the date; none is suggested. */
public final class FileAssemblyRules {
    private FileAssemblyRules() {}

    private static final Set<String> RECORDING_STATUSES = Set.of("COMPLETED", "ARCHIVED");
    private static final Set<String> ROLES = Set.of("PARTNER", "MANAGER");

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
}
