package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The daily digest is off until switched on, replaces the per-task alerts only for companies that switched it on, and never names a hidden task. */
class TasksDigestWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String scheduler() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksNotificationScheduler.java"); }
    private static String method(String s, String sig) {
        int a = s.indexOf(sig);
        assertTrue(a > 0, sig);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void theDigestIsOffUnlessTheCompanyTurnsItOn() throws IOException {
        String mig = read("src/main/resources/db/migration/V1368__task_settings.sql");
        assertTrue(mig.contains("daily_digest BOOLEAN     NOT NULL DEFAULT FALSE"));
        assertTrue(mig.contains("CREATE TABLE IF NOT EXISTS task_settings"));
        assertTrue(method(service(), "public TaskSettingsResponse getSettings").contains("!rows.isEmpty() && rows.get(0)"));
        assertTrue(method(service(), "public Set<UUID> digestTenantIds").contains("daily_digest = true"));
    }

    @Test void onlyAnAdministratorCanSwitchIt() throws IOException {
        String c = read("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java");
        int put = c.indexOf("@PutMapping(\"/settings\")");
        assertTrue(put > 0);
        assertTrue(c.substring(put, put + 90).contains("hasAuthority('TASKS_ADMIN')"));
        int get = c.indexOf("@GetMapping(\"/settings\")");
        assertTrue(c.substring(get, get + 90).contains("hasAuthority('TASKS_READ')"));
    }

    @Test void perTaskAlertsStepAsideOnlyForDigestCompanies() throws IOException {
        String s = scheduler();
        String soon = method(s, "public void checkDueSoon");
        assertTrue(soon.contains("digestTenants.contains(task.getTenantId().getValue())"));
        String over = method(s, "public void checkOverdue");
        int skip = over.indexOf("digestTenants.contains(task.getTenantId().getValue())");
        assertTrue(skip > 0 && skip < over.indexOf("markOverdueAlertSent"), "skipped before the task is marked, so switching the digest off restores the alert");
    }

    @Test void theDigestListsTasksOnlyOnBoardsTheAssigneeCanOpen() throws IOException {
        String m = method(service(), "public Map<UUID, List<TasksDigestRules.Item>> digestItems");
        assertTrue(m.contains("b.visibility = 'COMPANY' OR EXISTS"));
        assertTrue(m.contains("m.user_id = t.assignee_id"));
        assertTrue(m.contains("b.archived = false") && m.contains("t.deleted_at IS NULL"));
        assertTrue(m.contains("NOT IN ('DONE','CANCELLED')"));
        assertTrue(m.contains("t.tenant_id = ?"));
    }

    @Test void oneDigestPerPersonAndNoneWhenThereIsNothingToSay() throws IOException {
        String m = method(scheduler(), "private boolean sendDigest");
        assertTrue(m.contains("if (digest == null) return false;"));
        assertTrue(m.contains("NotificationType.TASK_DIGEST"));
    }
}
