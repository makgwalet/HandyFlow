package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source checks for round one: lists are mapped in batches, links are checked, and only active users are offered as assignees. */
class TasksServiceWiringTest {

    private static String src() throws IOException {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"));
    }

    private static String method(String s, String signature) {
        int a = s.indexOf(signature);
        assertTrue(a > 0, signature);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void theThreeListsAreMappedInBatches() throws IOException {
        String s = src();
        for (String sig : new String[]{"public List<TaskResponse> getMyTasks", "public List<TaskResponse> getOverdueTasks", "public List<TaskResponse> getLinkedTasks"}) {
            String m = method(s, sig);
            assertTrue(m.contains("toTaskResponses("), sig);
            assertFalse(m.contains("toTaskResponse(t"), sig + " must not map one task at a time");
        }
    }

    @Test void aBoardWithTasksIsMappedInBatchesPerColumn() throws IOException {
        String m = method(src(), "private BoardResponse toBoardResponse");
        assertTrue(m.contains("toTaskResponses("));
        assertFalse(m.contains("toTaskResponse(t"));
    }

    @Test void theBoardLoadFetchesNamesInOneQuery() throws IOException {
        String m = method(src(), "private List<TaskResponse> loadAllTasksForBoard");
        assertTrue(m.contains("userNames("));
        assertFalse(m.contains("resolveUserName"));
    }

    @Test void createAndUpdateCheckTheLinkedRecord() throws IOException {
        String s = src();
        String create = method(s, "public TaskResponse createTask");
        assertTrue(create.contains("requireLinkedRecord(tenantId, req.linkedEntityType(), req.linkedEntityId())"));
        String update = method(s, "public TaskResponse updateTask");
        assertTrue(update.contains("if (!req.clearLink()) requireLinkedRecord("));
        assertTrue(update.indexOf("requireLinkedRecord(") < update.indexOf("task.update("), "checked before anything changes");
    }

    @Test void onlyActiveUsersAreAssignable() throws IOException {
        String m = method(src(), "public List<UserOptionResponse> getAssignableUsers");
        assertTrue(m.contains("tenant_id = ?") && m.contains("status = 'ACTIVE'"));
    }
}
