package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TasksAccessRulesTest {
    private final UUID me = UUID.randomUUID(), other = UUID.randomUUID();

    @Test void aManagerMayChangeAnyTask() { assertTrue(TasksAccessRules.mayChangeProgress(true, me, other, other)); }
    @Test void aContributorMayChangeATaskAssignedToThem() { assertTrue(TasksAccessRules.mayChangeProgress(false, me, me, other)); }
    @Test void aContributorMayChangeATaskTheyCreated() { assertTrue(TasksAccessRules.mayChangeProgress(false, me, other, me)); }
    @Test void aContributorMayNotChangeSomeoneElsesTask() { assertFalse(TasksAccessRules.mayChangeProgress(false, me, other, other)); }
    @Test void anUnassignedTaskNobodyCreatedIsNotTheirs() { assertFalse(TasksAccessRules.mayChangeProgress(false, me, null, null)); }
    @Test void noUserMeansNoAccessUnlessManager() {
        assertFalse(TasksAccessRules.mayChangeProgress(false, null, null, null));
        assertTrue(TasksAccessRules.mayChangeProgress(true, null, null, null));
    }
}
