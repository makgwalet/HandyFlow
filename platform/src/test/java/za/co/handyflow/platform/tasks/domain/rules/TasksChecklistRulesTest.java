package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TasksChecklistRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);
    private static final UUID ME = UUID.randomUUID(), TASK_OWNER = UUID.randomUUID(), CREATOR = UUID.randomUUID(), ITEM_OWNER = UUID.randomUUID();

    @Test void overdueNeedsADatePastAndAnUntickedItem() {
        assertTrue(TasksChecklistRules.isOverdue(TODAY.minusDays(1), false, TODAY));
        assertFalse(TasksChecklistRules.isOverdue(TODAY, false, TODAY), "due today is not overdue");
        assertFalse(TasksChecklistRules.isOverdue(TODAY.minusDays(1), true, TODAY), "a ticked item is done");
        assertFalse(TasksChecklistRules.isOverdue(null, false, TODAY), "no date, never overdue");
    }

    @Test void anItemOwnerMayTickTheirItemOnATaskThatIsNotTheirs() {
        assertTrue(TasksAccessRules.mayTickItem(false, ITEM_OWNER, TASK_OWNER, CREATOR, ITEM_OWNER));
    }

    @Test void aStrangerMayNotTick() {
        assertFalse(TasksAccessRules.mayTickItem(false, ME, TASK_OWNER, CREATOR, ITEM_OWNER));
        assertFalse(TasksAccessRules.mayTickItem(false, ME, TASK_OWNER, CREATOR, null));
        assertFalse(TasksAccessRules.mayTickItem(false, null, TASK_OWNER, CREATOR, null));
    }

    @Test void taskOwnerCreatorAndManagersKeepTheirRights() {
        assertTrue(TasksAccessRules.mayTickItem(false, TASK_OWNER, TASK_OWNER, CREATOR, ITEM_OWNER));
        assertTrue(TasksAccessRules.mayTickItem(false, CREATOR, TASK_OWNER, CREATOR, ITEM_OWNER));
        assertTrue(TasksAccessRules.mayTickItem(true, ME, TASK_OWNER, CREATOR, null));
    }
}
