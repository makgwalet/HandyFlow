package za.co.handyflow.platform.creative.application.internal;

import java.util.Set;

/** Rules for a job's work plan. Pure. */
public final class CrePlanRules {

    private CrePlanRules() {}

    public static final Set<String> TASK_STATUSES = Set.of("TODO", "IN_PROGRESS", "DONE");

    /** The plan can be changed while the job is live; a delivered, invoiced or cancelled job's plan is a record. */
    public static boolean planEditable(String jobStatus) {
        return !Set.of("DELIVERED", "INVOICED", "CANCELLED").contains(jobStatus);
    }

    /** A milestone can be marked done only when none of its tasks is still open. */
    public static boolean canCompleteMilestone(int openTasks) { return openTasks == 0; }

    /** Done tasks as a whole percentage of all tasks; 0 when there are none. */
    public static int progressPercent(int done, int total) {
        if (total <= 0) return 0;
        return (int) Math.round(done * 100.0 / total);
    }
}
