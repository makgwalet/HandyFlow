package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Checklist items can have an owner and a due date: only active company users, existing items untouched, owner may tick. */
class TasksChecklistWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String method(String s, String sig) {
        int a = s.indexOf(sig);
        assertTrue(a > 0, sig);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void theMigrationOnlyAddsOptionalColumns() throws IOException {
        String m = read("src/main/resources/db/migration/V1369__task_checklist_owner.sql");
        assertTrue(m.contains("ADD COLUMN IF NOT EXISTS assignee_id UUID;"));
        assertTrue(m.contains("ADD COLUMN IF NOT EXISTS due_date    DATE;"));
        assertFalse(m.contains("NOT NULL") || m.contains("DROP") || m.contains("UPDATE "), "existing items must not change");
    }

    @Test void addAndChangeCheckTheOwnerIsACompanyUser() throws IOException {
        String s = service();
        assertTrue(method(s, "public TaskChecklistItemResponse addChecklistItem(TenantId tenantId, UUID taskId, AddChecklistItemRequest").contains("validateAssignee(tenantId, req.assigneeId())"));
        assertTrue(method(s, "public TaskChecklistItemResponse updateChecklistItem(").contains("validateAssignee(tenantId, req.assigneeId())"));
    }

    @Test void theOldRenameAndAddCallsStillWork() throws IOException {
        String s = service();
        assertTrue(method(s, "public TaskChecklistItemResponse addChecklistItem(TenantId tenantId, UUID taskId, String text)").contains("new AddChecklistItemRequest(text)"));
        assertTrue(method(s, "public TaskChecklistItemResponse updateChecklistItemText").contains("new UpdateChecklistItemRequest(text)"));
    }

    @Test void tickingUsesTheItemOwnerRule() throws IOException {
        String m = method(service(), "public TaskChecklistItemResponse toggleChecklistItem(TenantId tenantId, UUID taskId, UUID itemId, boolean completed,\n");
        assertTrue(m.contains("TasksAccessRules.mayTickItem(canManage, userId, task.getAssigneeId(), task.getCreatedBy(), item.getAssigneeId())"));
        assertTrue(m.indexOf("mayTickItem") < m.indexOf("item.setCompleted(completed)"));
    }

    @Test void aNewOwnerIsToldButNotWhenTheyGaveItToThemselves() throws IOException {
        String s = service();
        assertTrue(method(s, "private void notifyItemAssignment").contains("item.getAssigneeId().equals(actorId)"));
        assertTrue(method(s, "public TaskChecklistItemResponse updateChecklistItem(").contains("!item.getAssigneeId().equals(before)"));
    }

    @Test void changingTheOwnerStillNeedsManageAccess() throws IOException {
        String c = read("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java");
        int i = c.indexOf("@PutMapping(\"/{id}/checklist-items/{itemId}\")");
        assertTrue(i > 0 && c.substring(i, i + 150).contains("hasAuthority('TASKS_MANAGE')"));
        int a = c.indexOf("@PostMapping(\"/{id}/checklist-items\")");
        assertTrue(c.substring(a, a + 150).contains("hasAuthority('TASKS_MANAGE')"));
    }
}
