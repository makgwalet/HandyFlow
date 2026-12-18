package za.co.handyflow.platform.tasks.domain.rules;

import za.co.handyflow.platform.tasks.dto.BulkTaskRequest;
import za.co.handyflow.platform.tasks.dto.UpdateTaskRequest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Checks a change-several-tasks request and turns the simple actions into the ordinary single-task update. */
public final class TasksBulkRules {

    public static final String ASSIGN = "ASSIGN", PRIORITY = "PRIORITY", DUE_DATE = "DUE_DATE", MOVE = "MOVE", ADD_TAG = "ADD_TAG";
    public static final int MAX_TASKS = 100;
    private static final Set<String> ACTIONS = Set.of(ASSIGN, PRIORITY, DUE_DATE, MOVE, ADD_TAG);
    private static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");

    private TasksBulkRules() {}

    /** A readable problem with the request, or null when it can be run. */
    public static String problem(BulkTaskRequest r) {
        if (r == null || r.taskIds() == null || r.taskIds().isEmpty()) return "Choose at least one task";
        if (r.taskIds().size() > MAX_TASKS) return "You can change at most " + MAX_TASKS + " tasks at once";
        if (r.action() == null || !ACTIONS.contains(r.action())) return "Choose what to change";
        switch (r.action()) {
            case PRIORITY -> { if (r.priority() == null || !PRIORITIES.contains(r.priority())) return "Choose a priority"; }
            case MOVE -> { if (r.columnId() == null) return "Choose a list to move the tasks to"; }
            case ADD_TAG -> { if (r.tag() == null || r.tag().isBlank()) return "Type the tag to add"; }
            default -> { }
        }
        return null;
    }

    /** The tasks to change: each once, in the order given, nulls dropped. */
    public static List<UUID> distinctIds(List<UUID> ids) {
        return ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
    }

    /** The single-task update for ASSIGN, PRIORITY and DUE_DATE. Other actions are handled by the service. */
    public static UpdateTaskRequest toUpdate(BulkTaskRequest r) {
        return switch (r.action()) {
            case ASSIGN -> new UpdateTaskRequest(null, null, null, r.assigneeId(), null, null, null, null, null,
                    r.assigneeId() == null, false, false, false, false);
            case PRIORITY -> new UpdateTaskRequest(null, null, r.priority(), null, null, null, null, null, null,
                    false, false, false, false, false);
            case DUE_DATE -> new UpdateTaskRequest(null, null, null, null, null, r.dueDate(), null, null, null,
                    false, r.dueDate() == null, false, false, false);
            default -> throw new IllegalArgumentException("Not a plain update: " + r.action());
        };
    }
}
