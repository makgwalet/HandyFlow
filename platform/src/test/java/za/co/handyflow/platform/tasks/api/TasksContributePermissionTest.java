package za.co.handyflow.platform.tasks.api;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TASKS_CONTRIBUTE (V1364). Reads source, no Spring context. Pins which Tasks routes accept it, and that the migration gives it to
 * every TASKS_MANAGE holder so nobody loses or gains access on the day it runs.
 */
class TasksContributePermissionTest {

    private static final Path CONTROLLER = Path.of("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1364__tasks_contribute_permission.sql");
    private static final Pattern ROUTE = Pattern.compile(
            "@(Get|Post|Put|Delete|Patch)Mapping\\(([^)]*)\\)\\s*@PreAuthorize\\(\"([^\"]*)\"\\)\\s*(?:@Operation\\([^)]*\\)\\s*)?public\\s+[^\\n]*?\\s(\\w+)\\(");

    private static final List<String> CONTRIBUTE_ROUTES = List.of("completeTask", "addComment", "toggleChecklistItem", "logTime", "updateTimeLog", "deleteTimeLog");
    private static final String BOTH = "hasAnyAuthority('TASKS_CONTRIBUTE', 'TASKS_MANAGE')";

    private static String controller() throws IOException { return Files.readString(CONTROLLER); }

    @Test void exactlySixRoutesAcceptContribute() throws IOException {
        Matcher m = ROUTE.matcher(controller());
        int seen = 0;
        while (m.find()) {
            String method = m.group(4), guard = m.group(3);
            if (CONTRIBUTE_ROUTES.contains(method)) { assertEquals(BOTH, guard, method); seen++; }
            else assertFalse(guard.contains("TASKS_CONTRIBUTE"), method + " must not accept TASKS_CONTRIBUTE");
        }
        assertEquals(CONTRIBUTE_ROUTES.size(), seen);
    }

    @Test void editingAndDeletingStillNeedManage() throws IOException {
        Matcher m = ROUTE.matcher(controller());
        while (m.find()) {
            String method = m.group(4);
            if (List.of("createTask", "updateTask", "moveTask", "patchTask", "deleteTask", "addChecklistItem", "updateChecklistItem",
                    "deleteChecklistItem", "uploadAttachment", "deleteAttachment").contains(method)) {
                assertEquals("hasAuthority('TASKS_MANAGE')", m.group(3), method);
            }
        }
    }

    @Test void theControllerPassesTheCallersLevelToTheService() throws IOException {
        String c = controller();
        assertTrue(c.contains("tasksService.completeTask(TenantContext.getTenantIdAsObject(), id, canManage(),"));
        assertTrue(c.contains("canManage(), TenantContext.getCurrentUserId())"), "toggle passes it too");
    }

    @Test void theMigrationCreatesTheCatalogueRowAndCopiesFromManage() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertTrue(sql.contains("'TASKS_CONTRIBUTE'"));
        assertTrue(sql.contains("old.name = 'TASKS_MANAGE'"));
        assertTrue(sql.contains("ON CONFLICT (name) DO NOTHING"));
        assertTrue(sql.contains("NOT EXISTS"), "a rerun grants nothing");
        assertTrue(sql.contains("token_version = t.token_version + 1"));
        assertFalse(sql.contains("'TASKS_ADMIN'"), "nothing is taken from or given to ADMIN holders here");
    }
}
