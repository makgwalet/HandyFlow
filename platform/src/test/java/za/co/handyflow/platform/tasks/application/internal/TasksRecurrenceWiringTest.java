package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** A repeating task makes one next copy when it is finished, however it was finished, and never a second one. */
class TasksRecurrenceWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String method(String s, String sig) {
        int a = s.indexOf(sig);
        assertTrue(a > 0, sig);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void theMigrationOnlyAddsOptionalColumnsAndASanityCheck() throws IOException {
        String m = read("src/main/resources/db/migration/V1371__task_recurrence.sql");
        assertTrue(m.contains("recurrence_unit       VARCHAR(10);") && m.contains("recurrence_every      INTEGER;") && m.contains("recurrence_spawned_at TIMESTAMP;"));
        assertTrue(m.contains("NOT VALID"), "existing rows are not rechecked");
        assertFalse(m.contains("NOT NULL") && m.contains("DEFAULT"), "existing tasks stay non-repeating");
        assertFalse(m.contains("DROP") || m.contains("UPDATE "));
    }

    @Test void completingAndMovingIntoDoneBothMakeTheNextCopy() throws IOException {
        String s = service();
        assertTrue(method(s, "public TaskResponse completeTask(TenantId tenantId, UUID taskId, boolean canManage, UUID userId)").contains("createNextCopy(tenantId, task, userId)"));
        String move = method(s, "public TaskResponse moveTask(TenantId tenantId, UUID taskId, MoveTaskRequest req, UUID actorId)");
        assertTrue(move.contains("boolean wasDone = task.getCompletedAt() != null;"));
        assertTrue(move.contains("if (!wasDone && task.getCompletedAt() != null) createNextCopy(tenantId, task, actorId);"));
    }

    @Test void onlyOneCopyIsEverMadePerTask() throws IOException {
        String m = method(service(), "private void createNextCopy");
        assertTrue(m.contains("if (rec == null || rec.spawned()) return;"));
        assertTrue(m.indexOf("taskRepo.save(next)") < m.indexOf("recurrence_spawned_at = NOW()"));
    }

    @Test void theCopyStartsFreshButKeepsTheRepeatSetting() throws IOException {
        String m = method(service(), "private void createNextCopy");
        assertTrue(m.contains("copy.setOwner(i.getAssigneeId(), null, false, false)"), "checklist items come back unticked, with their owner and no date");
        assertTrue(m.contains("writeRecurrence(tenantId, next.getId(), rec.unit(), rec.every())"));
        assertFalse(m.contains("commentRepo") || m.contains("timeLogRepo") || m.contains("attachmentRepo"), "comments, time and files are not copied");
    }

    @Test void aRepeatingTaskMustHaveADueDate() throws IOException {
        String s = service();
        assertTrue(method(s, "private void requireRecurrenceOk").contains("A repeating task needs a due date"));
        assertTrue(method(s, "public TaskResponse createTask").contains("requireRecurrenceOk(req.recurrenceUnit(), req.recurrenceEvery(), req.dueDate())"));
        assertTrue(method(s, "public TaskResponse updateTask").contains("requireRecurrenceOk(newUnit, newEvery, newDue)"));
    }

    @Test void savingTheSameRepeatSettingDoesNotAllowAnotherCopy() throws IOException {
        String m = method(service(), "public TaskResponse updateTask");
        assertTrue(m.contains("Objects.equals(existing == null ? null : existing.unit(), newUnit)"));
        assertTrue(m.contains("writeRecurrence(tenantId, task.getId(), newUnit, newEvery)"));
    }
}
