package za.co.handyflow.platform.tasks.domain.rules;

import java.time.LocalDate;

/** Small rules for checklist items that have an owner and a due date. */
public final class TasksChecklistRules {

    private TasksChecklistRules() {}

    /** Overdue means due before today and not yet ticked. An item with no date is never overdue. */
    public static boolean isOverdue(LocalDate dueDate, boolean completed, LocalDate today) {
        return dueDate != null && !completed && dueDate.isBefore(today);
    }
}
