package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Tags are cleaned before they are stored, written only to the task's own company, and never suggested from a board the viewer cannot open. */
class TasksTagsWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String method(String s, String sig) {
        int a = s.indexOf(sig);
        assertTrue(a > 0, sig);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void createCleansTagsBeforeSavingAndOnlyWritesWhenThereAreSome() throws IOException {
        String m = method(service(), "public TaskResponse createTask");
        assertTrue(m.indexOf("cleanTags(req.tags())") > 0 && m.indexOf("cleanTags(req.tags())") < m.indexOf("taskRepo.save(task)"));
        assertTrue(m.contains("if (!tags.isEmpty()) writeTags("));
    }

    @Test void updateLeavesTagsAloneWhenNoneAreSent() throws IOException {
        String m = method(service(), "public TaskResponse updateTask");
        assertTrue(m.contains("req.tags() == null ? null : cleanTags(req.tags())"));
        assertTrue(m.contains("if (tags != null) writeTags("));
    }

    @Test void writingTagsIsScopedToTheCompanyAndFlushesFirst() throws IOException {
        String m = method(service(), "private void writeTags");
        assertTrue(m.indexOf("taskRepo.flush()") > 0 && m.indexOf("taskRepo.flush()") < m.indexOf("UPDATE tasks"));
        assertTrue(m.contains("WHERE id = ? AND tenant_id = ?"));
    }

    @Test void badTagsAreAReadableBadRequest() throws IOException {
        String m = method(service(), "private List<String> cleanTags");
        assertTrue(m.contains("HttpStatus.BAD_REQUEST") && m.contains("INVALID_TAGS"));
    }

    @Test void suggestionsLeaveOutHiddenBoards() throws IOException {
        String m = method(service(), "public List<String> getTagOptions");
        assertTrue(m.contains("hiddenBoardIds(tenantId)") && m.contains("!hidden.contains("));
        assertTrue(m.contains("t.tenant_id = ?") && m.contains("t.deleted_at IS NULL"));
    }

    @Test void everyTaskListCarriesItsTags() throws IOException {
        String s = service();
        assertTrue(method(s, "private List<TaskResponse> toTaskResponses").contains("tagsByTaskIds(ids)"));
        assertTrue(method(s, "private TaskResponse toTaskResponse(Task t").contains("tagsByTaskIds(List.of(t.getId()))"));
    }

    @Test void theSuggestionRouteNeedsReadAccess() throws IOException {
        String c = read("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java");
        int i = c.indexOf("@GetMapping(\"/tags\")");
        assertTrue(i > 0);
        assertTrue(c.substring(i, i + 90).contains("hasAuthority('TASKS_READ')"));
    }
}
