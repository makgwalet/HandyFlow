package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Members-only boards: every door into a board or a task checks access, lists leave hidden boards out, and nothing changes by default. */
class TasksBoardAccessWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }

    private static String method(String s, String signature) {
        int a = s.indexOf(signature);
        assertTrue(a > 0, signature);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void findBoardChecksAccessAndReportsNotFound() throws IOException {
        String m = method(service(), "private TaskBoard findBoard");
        assertTrue(m.contains("requireBoardVisible(") && m.contains("new ResourceNotFoundException(\"Board\""));
    }

    @Test void findTaskChecksTheTasksBoard() throws IOException {
        String m = method(service(), "private Task findTask");
        assertTrue(m.contains("requireBoardVisible(tenantId, task.getBoardId()") && m.contains("new ResourceNotFoundException(\"Task\""));
    }

    @Test void noRequestMeansNoCheck() throws IOException {
        String m = method(service(), "private void requireBoardVisible");
        assertTrue(m.contains("viewer == null") && m.contains("!TasksBoardAccessRules.isMembersOnly(visibility)"));
    }

    @Test void aSupportSessionIsNeverAMemberOrAnAdministrator() throws IOException {
        String s = service();
        assertTrue(method(s, "private boolean viewerIsTasksAdmin").contains("SUPPORT_VIEWER.equals(viewer)"));
        assertTrue(method(s, "private void requireBoardVisible").contains("!SUPPORT_VIEWER.equals(viewer) && isBoardMember("));
    }

    @Test void anAdministratorGettingInIsRecordedOncePerHalfHour() throws IOException {
        String m = method(service(), "private void requireBoardVisible");
        assertTrue(m.contains("ADMIN_OPENED") && m.contains("NOT EXISTS") && m.contains("30 minutes"));
    }

    @Test void theBoardListAndTheTaskListsLeaveHiddenBoardsOut() throws IOException {
        String s = service();
        assertTrue(method(s, "public List<BoardResponse> getBoards").contains(".filter(b -> !hidden.contains(b.getId()))"));
        for (String sig : new String[]{"public List<TaskResponse> getMyTasks", "public List<TaskResponse> getOverdueTasks", "public List<TaskResponse> getLinkedTasks"})
            assertTrue(method(s, sig).contains("withoutHiddenBoards("), sig);
        assertTrue(method(s, "public TasksSummaryResponse getSummary").contains("summaryWithout("));
    }

    @Test void administratorsHideNothingFromThemselves() throws IOException {
        String m = method(service(), "private Set<UUID> hiddenBoardIds");
        assertTrue(m.contains("viewerIsTasksAdmin(viewer)") && m.contains("return Set.of()"));
    }

    @Test void changingAccessNeedsAdminAndIsRecorded() throws IOException {
        String c = read("src/main/java/za/co/handyflow/platform/tasks/api/TasksController.java");
        int put = c.indexOf("@PutMapping(\"/boards/{id}/access\")");
        int log = c.indexOf("@GetMapping(\"/boards/{id}/access-log\")");
        int get = c.indexOf("@GetMapping(\"/boards/{id}/access\")");
        assertTrue(put > 0 && log > 0 && get > 0);
        assertTrue(c.substring(put, put + 120).contains("hasAuthority('TASKS_ADMIN')"));
        assertTrue(c.substring(log, log + 120).contains("hasAuthority('TASKS_ADMIN')"));
        assertTrue(c.substring(get, get + 120).contains("hasAuthority('TASKS_READ')"));
        String m = method(service(), "public BoardAccessResponse updateBoardAccess");
        assertTrue(m.contains("ACCESS_CHANGED") && m.contains("status = 'ACTIVE'"));
        assertTrue(m.indexOf("requireMembers(") < m.indexOf("INSERT INTO task_board_members"), "validated before anything is written");
    }

    @Test void theMigrationChangesNothingByDefault() throws IOException {
        String sql = read("src/main/resources/db/migration/V1366__task_board_visibility.sql");
        assertTrue(sql.contains("visibility VARCHAR(10) NOT NULL DEFAULT 'COMPANY'"));
        assertTrue(sql.contains("IF NOT EXISTS"));
        assertFalse(sql.toUpperCase().contains("UPDATE TASK") || sql.toUpperCase().contains("DROP "));
    }

    @Test void historyAndAuditAreOnlyEverAdded() throws IOException {
        String s = service();
        assertFalse(s.contains("UPDATE task_board_audit") || s.contains("DELETE FROM task_board_audit"));
    }
}
