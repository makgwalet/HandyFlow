package za.co.handyflow.platform.tasks.domain.rules;

import java.util.UUID;

/**
 * Who may complete a task or tick its checklist.
 * Someone with TASKS_MANAGE may do it on any task, as before. Someone who only has TASKS_CONTRIBUTE may do it on a task assigned to them
 * or created by them, and nothing else.
 */
public final class TasksAccessRules {

    public static final String MANAGE = "TASKS_MANAGE";
    public static final String CONTRIBUTE = "TASKS_CONTRIBUTE";

    private TasksAccessRules() {}

    public static boolean mayChangeProgress(boolean canManage, UUID userId, UUID assigneeId, UUID createdBy) {
        if (canManage) return true;
        if (userId == null) return false;
        return userId.equals(assigneeId) || userId.equals(createdBy);
    }
}
