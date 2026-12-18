package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Time entries can be edited and deleted, by their author or a manager, and every change leaves a line in the task history. */
class TasksTimeEntryWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String controller() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java"); }

    private static String method(String s, String signature) {
        int a = s.indexOf(signature);
        assertTrue(a > 0, signature);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void deleteWritesTheHistoryBeforeRemovingTheEntry() throws IOException {
        String m = method(service(), "public void deleteTimeLog");
        assertTrue(m.contains("requireMayChangeTimeEntry("));
        assertTrue(m.indexOf("recordActivity(") > 0 && m.indexOf("recordActivity(") < m.indexOf("timeLogRepo.delete("));
        assertTrue(m.indexOf("requireMayChangeTimeEntry(") < m.indexOf("timeLogRepo.delete("));
    }

    @Test void editChecksWhoBeforeChangingAnything() throws IOException {
        String m = method(service(), "public TimeLogResponse updateTimeLog");
        assertTrue(m.indexOf("requireMayChangeTimeEntry(") > 0 && m.indexOf("requireMayChangeTimeEntry(") < m.indexOf("entry.update("));
        assertTrue(m.contains("TIME_EDITED"));
    }

    @Test void anEntryMustBelongToTheTaskAndTheCompany() throws IOException {
        String m = method(service(), "private TaskTimeLog findTimeLog");
        assertTrue(m.contains("getTaskId().equals(taskId)") && m.contains("getTenantId().equals(tenantId.getValue())"));
    }

    @Test void loggingTimeIsRecordedToo() throws IOException {
        assertTrue(method(service(), "public TimeLogResponse logTime").contains("TIME_LOGGED"));
    }

    @Test void historyIsReadOnlyAndTenantScoped() throws IOException {
        String m = method(service(), "public List<TaskActivityResponse> getActivity");
        assertTrue(m.contains("tenant_id = ?") && m.contains("task_id = ?"));
        String s = service();
        assertFalse(s.contains("UPDATE task_activity") || s.contains("DELETE FROM task_activity"), "history is only ever added to");
    }

    @Test void theThreeRoutesAreGuarded() throws IOException {
        String c = controller();
        int put = c.indexOf("@PutMapping(\"/{id}/time/{logId}\")");
        int del = c.indexOf("@DeleteMapping(\"/{id}/time/{logId}\")");
        int act = c.indexOf("@GetMapping(\"/{id}/activity\")");
        assertTrue(put > 0 && del > 0 && act > 0);
        assertTrue(c.substring(put, put + 140).contains("hasAnyAuthority('TASKS_CONTRIBUTE', 'TASKS_MANAGE')"));
        assertTrue(c.substring(del, del + 140).contains("hasAnyAuthority('TASKS_CONTRIBUTE', 'TASKS_MANAGE')"));
        assertTrue(c.substring(act, act + 100).contains("hasAuthority('TASKS_READ')"));
    }

    @Test void theMigrationOnlyCreatesTheTable() throws IOException {
        String sql = read("src/main/resources/db/migration/V1365__task_activity.sql");
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS task_activity"));
        assertFalse(sql.toUpperCase().contains("DROP ") || sql.toUpperCase().contains("ALTER TABLE tasks"));
    }

    @Test void everyTaskEventIsRecorded() throws IOException {
        String s = service();
        assertTrue(method(s, "public TaskResponse createTask").contains("TASK_CREATED"));
        assertTrue(method(s, "public TaskResponse updateTask").contains("recordUpdateActivity("));
        assertTrue(method(s, "public TaskResponse moveTask(TenantId tenantId, UUID taskId, MoveTaskRequest req, UUID actorId)").contains("TASK_MOVED"));
        assertTrue(method(s, "public TaskResponse completeTask(TenantId tenantId, UUID taskId, boolean canManage").contains("TASK_COMPLETED"));
        assertTrue(method(s, "public TaskResponse addComment").contains("COMMENT_ADDED"));
        String upd = method(s, "private void recordUpdateActivity");
        for (String k : new String[]{"TASK_ASSIGNED", "TASK_UNASSIGNED", "DUE_DATE_CHANGED", "PRIORITY_CHANGED", "LINK_CHANGED"}) assertTrue(upd.contains(k), k);
    }

    @Test void aReorderWithinTheSameColumnIsNotAMove() throws IOException {
        String m = method(service(), "public TaskResponse moveTask(TenantId tenantId, UUID taskId, MoveTaskRequest req, UUID actorId)");
        assertTrue(m.contains("!col.getId().equals(fromColumnId)"));
    }

    @Test void theControllerPassesTheActorToMove() throws IOException {
        String c = controller();
        assertFalse(c.contains("moveTask(TenantContext.getTenantIdAsObject(), id, req)"));
        assertTrue(c.contains("moveTask(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId())"));
    }

    @Test void aCommentTellsMentionedPeopleThenAssigneeCreatorAndWatchers() throws IOException {
        String m = method(service(), "private void notifyComment");
        assertTrue(m.contains("TasksNotifyRules.commentAudience(") && m.contains("task_watchers"));
        assertTrue(m.contains("activeUsersAmong(tenantId, mentionIds)"), "mentions are limited to active users of the company");
        assertTrue(m.contains("usersWhoMaySee(task.getBoardId(), candidates)"), "nobody outside a members-only board is told");
        assertTrue(m.contains("seen::contains"));
    }
}
