package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Following a task: you follow as yourself, only a task you can see, and only members of a members-only board hear about its comments. */
class TasksWatchersWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String method(String s, String sig) {
        int a = s.indexOf(sig);
        assertTrue(a > 0, sig);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void followingChecksTheTaskIsVisibleAndIsIdempotent() throws IOException {
        String m = method(service(), "public TaskWatchersResponse watch");
        assertTrue(m.indexOf("findTask(") > 0 && m.indexOf("findTask(") < m.indexOf("INSERT INTO task_watchers"));
        assertTrue(m.contains("ON CONFLICT DO NOTHING"));
    }

    @Test void unfollowingOnlyRemovesTheCallersOwnRow() throws IOException {
        String m = method(service(), "public TaskWatchersResponse unwatch");
        assertTrue(m.contains("task_id = ? AND user_id = ?") && m.contains("taskId, userId"));
    }

    @Test void theRoutesActAsTheSignedInUser() throws IOException {
        String c = read("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java");
        for (String r : new String[]{"@GetMapping(\"/{id}/watchers\")", "@PostMapping(\"/{id}/watch\")", "@DeleteMapping(\"/{id}/watch\")"}) {
            int i = c.indexOf(r);
            assertTrue(i > 0, r);
            assertTrue(c.substring(i, i + 110).contains("hasAuthority('TASKS_READ')"), r);
        }
        assertFalse(c.contains("@PathVariable UUID userId"), "nobody can follow on someone else's behalf");
    }

    @Test void theMigrationOnlyAddsATable() throws IOException {
        String sql = read("src/main/resources/db/migration/V1367__task_watchers.sql");
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS task_watchers"));
        assertFalse(sql.toUpperCase().contains("DROP ") || sql.toUpperCase().contains("ALTER TABLE"));
    }

    @Test void theCommentRequestStillAcceptsABodyAlone() throws IOException {
        String r = read("src/main/java/za/co/handyflow/platform/tasks/dto/AddTaskCommentRequest.java");
        assertTrue(r.contains("List<UUID> mentionIds") && r.contains("public AddTaskCommentRequest(String body)"));
    }
}
