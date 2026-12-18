package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Changing several tasks at once goes through the ordinary single-task paths, so every check, history line and notice still applies. */
class TasksBulkWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String method(String s, String sig) {
        int a = s.indexOf(sig);
        assertTrue(a > 0, sig);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void theRequestIsCheckedBeforeAnyTaskIsTouched() throws IOException {
        String m = method(service(), "public BulkTaskResponse bulkChange");
        assertTrue(m.indexOf("TasksBulkRules.problem(req)") > 0 && m.indexOf("TasksBulkRules.problem(req)") < m.indexOf("for (UUID taskId"));
        assertTrue(m.contains("INVALID_BULK"));
    }

    @Test void everyTaskGoesThroughTheNormalUpdateOrMove() throws IOException {
        String m = method(service(), "public BulkTaskResponse bulkChange");
        assertTrue(m.contains("moveTask(tenantId, taskId,"));
        assertTrue(m.contains("updateTask(tenantId, taskId,"));
        assertFalse(m.contains("jdbc.update"), "no shortcut around the single-task checks");
        assertFalse(m.contains("taskRepo.save"), "no shortcut around the single-task checks");
    }

    @Test void oneBadTaskIsReportedAndTheRestCarryOn() throws IOException {
        String m = method(service(), "public BulkTaskResponse bulkChange");
        assertTrue(m.contains("catch (HandyFlowException e)") && m.contains("catch (ResourceNotFoundException e)"));
        assertTrue(m.contains("Could not change this task"), "unexpected errors are not shown to the person");
        assertFalse(m.contains("getMessage()") && m.contains("catch (RuntimeException e) {\n                log.warn(\"Bulk change failed for task={}: {}\", taskId, e.toString());\n                failed.add(new BulkTaskResponse.Failure(taskId, e.getMessage"));
    }

    @Test void addingATagKeepsTheTagsAlreadyThere() throws IOException {
        String m = method(service(), "public BulkTaskResponse bulkChange");
        assertTrue(m.contains("tagsByTaskIds(List.of(taskId))") && m.contains("merged.add(req.tag())"));
    }

    @Test void onlyManagersCanUseIt() throws IOException {
        String c = read("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java");
        int i = c.indexOf("@PostMapping(\"/bulk\")");
        assertTrue(i > 0 && c.substring(i, i + 150).contains("hasAuthority('TASKS_MANAGE')"));
    }
}
