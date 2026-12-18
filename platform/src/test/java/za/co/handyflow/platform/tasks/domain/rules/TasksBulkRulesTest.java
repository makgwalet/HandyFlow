package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.tasks.dto.BulkTaskRequest;
import za.co.handyflow.platform.tasks.dto.UpdateTaskRequest;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TasksBulkRulesTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), WHO = UUID.randomUUID(), COL = UUID.randomUUID();

    private static BulkTaskRequest req(List<UUID> ids, String action, UUID who, String pri, LocalDate due, UUID col, String tag) {
        return new BulkTaskRequest(ids, action, who, pri, due, col, tag);
    }

    @Test void needsTasksAndAKnownAction() {
        assertNotNull(TasksBulkRules.problem(req(List.of(), "ASSIGN", WHO, null, null, null, null)));
        assertNotNull(TasksBulkRules.problem(req(null, "ASSIGN", WHO, null, null, null, null)));
        assertNotNull(TasksBulkRules.problem(req(List.of(A), "DELETE", null, null, null, null, null)));
        assertNotNull(TasksBulkRules.problem(req(List.of(A), null, null, null, null, null, null)));
        assertNull(TasksBulkRules.problem(req(List.of(A), "ASSIGN", WHO, null, null, null, null)));
    }

    @Test void atMostOneHundredTasks() {
        List<UUID> many = new ArrayList<>();
        for (int i = 0; i < 101; i++) many.add(UUID.randomUUID());
        assertNotNull(TasksBulkRules.problem(req(many, "ASSIGN", WHO, null, null, null, null)));
        assertNull(TasksBulkRules.problem(req(many.subList(0, 100), "ASSIGN", WHO, null, null, null, null)));
    }

    @Test void eachActionNeedsItsOwnValue() {
        assertNotNull(TasksBulkRules.problem(req(List.of(A), "PRIORITY", null, "SOON", null, null, null)));
        assertNull(TasksBulkRules.problem(req(List.of(A), "PRIORITY", null, "HIGH", null, null, null)));
        assertNotNull(TasksBulkRules.problem(req(List.of(A), "MOVE", null, null, null, null, null)));
        assertNull(TasksBulkRules.problem(req(List.of(A), "MOVE", null, null, null, COL, null)));
        assertNotNull(TasksBulkRules.problem(req(List.of(A), "ADD_TAG", null, null, null, null, "  ")));
        assertNull(TasksBulkRules.problem(req(List.of(A), "ADD_TAG", null, null, null, null, "Urgent")));
    }

    @Test void assignAndDueDateCanAlsoClear() {
        assertNull(TasksBulkRules.problem(req(List.of(A), "ASSIGN", null, null, null, null, null)));
        assertNull(TasksBulkRules.problem(req(List.of(A), "DUE_DATE", null, null, null, null, null)));
    }

    @Test void repeatedAndNullIdsAreDroppedKeepingOrder() {
        assertEquals(List.of(A, B), TasksBulkRules.distinctIds(java.util.Arrays.asList(A, null, B, A)));
    }

    @Test void assignBuildsAnAssignOrAnUnassign() {
        UpdateTaskRequest set = TasksBulkRules.toUpdate(req(List.of(A), "ASSIGN", WHO, null, null, null, null));
        assertEquals(WHO, set.assigneeId());
        assertFalse(set.clearAssignee());
        UpdateTaskRequest clear = TasksBulkRules.toUpdate(req(List.of(A), "ASSIGN", null, null, null, null, null));
        assertNull(clear.assigneeId());
        assertTrue(clear.clearAssignee());
    }

    @Test void dueDateBuildsASetOrAClear() {
        LocalDate d = LocalDate.of(2026, 12, 24);
        assertEquals(d, TasksBulkRules.toUpdate(req(List.of(A), "DUE_DATE", null, null, d, null, null)).dueDate());
        assertTrue(TasksBulkRules.toUpdate(req(List.of(A), "DUE_DATE", null, null, null, null, null)).clearDueDate());
    }

    @Test void priorityTouchesNothingElse() {
        UpdateTaskRequest u = TasksBulkRules.toUpdate(req(List.of(A), "PRIORITY", null, "HIGH", null, null, null));
        assertEquals("HIGH", u.priority());
        assertNull(u.title());
        assertNull(u.assigneeId());
        assertNull(u.dueDate());
        assertFalse(u.clearAssignee() || u.clearDueDate() || u.clearDescription() || u.clearEstimatedHours() || u.clearLink());
        assertNull(u.tags());
    }
}
