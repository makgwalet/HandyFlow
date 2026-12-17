package za.co.handyflow.platform.tasks.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Who is told when someone comments on a task. */
public final class TasksNotifyRules {

    private TasksNotifyRules() {}

    /**
     * The assignee first, then the person who created the task. Nobody is told about their own comment, nobody twice,
     * and an unassigned task or one with no known creator simply has fewer people to tell.
     */
    public static List<UUID> commentRecipients(UUID assigneeId, UUID createdBy, UUID authorId) {
        List<UUID> out = new ArrayList<>(2);
        for (UUID id : new UUID[]{assigneeId, createdBy}) {
            if (id != null && !Objects.equals(id, authorId) && !out.contains(id)) out.add(id);
        }
        return out;
    }
}
