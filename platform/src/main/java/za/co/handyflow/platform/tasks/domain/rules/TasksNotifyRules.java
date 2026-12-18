package za.co.handyflow.platform.tasks.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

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

    /** Who hears about a comment: people it mentions (told they were mentioned) and everyone else involved (told of the comment). */
    public record CommentAudience(List<UUID> mentioned, List<UUID> others) {}

    /**
     * Mentioned people first. The others are the assignee, the creator and the watchers, in that order. The author is never told, nobody
     * is told twice (a mentioned person gets only the mention), and anyone who cannot see the task's board is left out, so a members-only
     * board's title never reaches someone outside it.
     */
    public static CommentAudience commentAudience(UUID assigneeId, UUID createdBy, UUID authorId, List<UUID> watchers,
                                                   List<UUID> mentioned, Predicate<UUID> canSee) {
        List<UUID> men = new ArrayList<>();
        if (mentioned != null) for (UUID id : mentioned) {
            if (id != null && !Objects.equals(id, authorId) && !men.contains(id) && canSee.test(id)) men.add(id);
        }
        List<UUID> others = new ArrayList<>();
        List<UUID> candidates = new ArrayList<>();
        candidates.add(assigneeId);
        candidates.add(createdBy);
        if (watchers != null) candidates.addAll(watchers);
        for (UUID id : candidates) {
            if (id != null && !Objects.equals(id, authorId) && !men.contains(id) && !others.contains(id) && canSee.test(id)) others.add(id);
        }
        return new CommentAudience(List.copyOf(men), List.copyOf(others));
    }
}
