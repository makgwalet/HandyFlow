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
}
