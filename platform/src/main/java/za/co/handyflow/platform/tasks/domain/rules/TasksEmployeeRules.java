package za.co.handyflow.platform.tasks.domain.rules;

import java.util.Set;

/** Whether an employee may be linked to a task: employment active (working or on leave); not suspended, terminated or removed. Pure. */
public final class TasksEmployeeRules {
    private TasksEmployeeRules() {}

    public static final Set<String> LINKABLE_STATUSES = Set.of("ACTIVE", "ON_LEAVE");

    /** Null when the employee may be linked, otherwise the plain reason. {@code status} is null when no such employee exists in the company. */
    public static String problem(String status, boolean removed) {
        if (status == null || removed) return "That employee was not found in this company.";
        if (!LINKABLE_STATUSES.contains(status)) return "That employee is no longer employed (" + status.toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + "), so they cannot be linked to a task.";
        return null;
    }
}
