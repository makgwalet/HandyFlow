package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TasksNotifyRulesTest {
    private final UUID assignee = UUID.randomUUID(), creator = UUID.randomUUID(), third = UUID.randomUUID();

    @Test void assigneeAndCreatorAreBothTold() {
        assertEquals(List.of(assignee, creator), TasksNotifyRules.commentRecipients(assignee, creator, third));
    }
    @Test void theCommenterIsNeverTold() {
        assertEquals(List.of(creator), TasksNotifyRules.commentRecipients(assignee, creator, assignee));
        assertEquals(List.of(assignee), TasksNotifyRules.commentRecipients(assignee, creator, creator));
    }
    @Test void aPersonWhoIsBothIsToldOnce() {
        assertEquals(List.of(assignee), TasksNotifyRules.commentRecipients(assignee, assignee, third));
    }
    @Test void anUnassignedTaskTellsTheCreator() { assertEquals(List.of(creator), TasksNotifyRules.commentRecipients(null, creator, third)); }
    @Test void noAssigneeNoCreatorNobodyToTell() { assertEquals(List.of(), TasksNotifyRules.commentRecipients(null, null, third)); }
    @Test void commentingOnYourOwnUnassignedTaskTellsNobody() { assertEquals(List.of(), TasksNotifyRules.commentRecipients(null, creator, creator)); }

    private static final java.util.function.Predicate<UUID> EVERYONE = id -> true;

    @Test void watchersAreToldAfterTheAssigneeAndCreator() {
        UUID w1 = new UUID(1, 1), w2 = new UUID(1, 2);
        var a = TasksNotifyRules.commentAudience(assignee, creator, third, List.of(w1, w2), List.of(), EVERYONE);
        assertEquals(List.of(assignee, creator, w1, w2), a.others());
        assertEquals(List.of(), a.mentioned());
    }
    @Test void aMentionedPersonGetsOnlyTheMention() {
        var a = TasksNotifyRules.commentAudience(assignee, creator, third, List.of(assignee), List.of(assignee, new UUID(2, 2)), EVERYONE);
        assertEquals(List.of(assignee, new UUID(2, 2)), a.mentioned());
        assertEquals(List.of(creator), a.others());
    }
    @Test void theAuthorIsNeverToldEvenIfWatchingOrMentioned() {
        var a = TasksNotifyRules.commentAudience(assignee, creator, third, List.of(third), List.of(third), EVERYONE);
        assertFalse(a.mentioned().contains(third));
        assertFalse(a.others().contains(third));
    }
    @Test void aDuplicateInAnyListIsToldOnce() {
        var a = TasksNotifyRules.commentAudience(assignee, assignee, third, List.of(assignee, assignee), List.of(new UUID(3, 3), new UUID(3, 3)), EVERYONE);
        assertEquals(List.of(assignee), a.others());
        assertEquals(List.of(new UUID(3, 3)), a.mentioned());
    }
    @Test void someoneWhoCannotSeeTheBoardIsLeftOut() {
        UUID outsider = new UUID(4, 4);
        var a = TasksNotifyRules.commentAudience(outsider, creator, third, List.of(outsider), List.of(outsider), id -> !id.equals(outsider));
        assertEquals(List.of(), a.mentioned());
        assertEquals(List.of(creator), a.others());
    }
    @Test void nothingToSendWhenNobodyIsInvolved() {
        var a = TasksNotifyRules.commentAudience(null, null, third, null, null, EVERYONE);
        assertTrue(a.mentioned().isEmpty() && a.others().isEmpty());
    }
}
