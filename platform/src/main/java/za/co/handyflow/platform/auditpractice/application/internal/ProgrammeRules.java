package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.Set;

/** Rules for the audit programme of an engagement. Pure, so tested without Spring or a database. */
public final class ProgrammeRules {

    private ProgrammeRules() {}

    public static final Set<String> STATUSES = Set.of("NOT_STARTED", "IN_PROGRESS", "DONE", "NOT_APPLICABLE");

    public static String instantiateProblem(String engagementStatus, boolean templateIsProgramme, boolean hasPublished, boolean alreadyAdded) {
        String p = PlanningRules.editableProblem(engagementStatus);
        if (p != null) return "A programme can be added only while the engagement is in planning, fieldwork or review";
        if (!templateIsProgramme) return "Only an audit programme can be added to an engagement";
        if (!hasPublished) return "This programme has no published version yet";
        if (alreadyAdded) return "This version of the programme is already on the engagement";
        return null;
    }

    /** Done needs a conclusion; not applicable needs the reason. */
    public static String stepProblem(String engagementStatus, String status, String conclusion, String naReason) {
        String p = PlanningRules.editableProblem(engagementStatus);
        if (p != null) return "Programme steps can be changed only while the engagement is in planning, fieldwork or review";
        if (status == null || !STATUSES.contains(status)) return "Choose a status";
        if ("DONE".equals(status) && (conclusion == null || conclusion.isBlank())) return "Record the conclusion before marking a step done";
        if ("NOT_APPLICABLE".equals(status) && (naReason == null || naReason.isBlank())) return "Record why the step does not apply";
        if (conclusion != null && conclusion.length() > 10_000) return "The conclusion is too long (10 000 characters at most)";
        if (naReason != null && naReason.length() > 2000) return "The reason is too long (2 000 characters at most)";
        return null;
    }

}
